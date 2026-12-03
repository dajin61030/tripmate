package com.tripmate.member;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Gmail send-only OAuth credentials belong to the service, never to registering users. */
@Component
public class GmailApiEmailVerificationSender implements EmailVerificationSender {
    static final URI TOKEN_URI = URI.create("https://oauth2.googleapis.com/token");
    static final URI SEND_URI = URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send");
    private static final Logger log = LoggerFactory.getLogger(GmailApiEmailVerificationSender.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(5);

    private final String clientId;
    private final String clientSecret;
    private final String refreshToken;
    private final String fromEmail;
    private final Clock clock;
    private final RestClient client;
    private AccessToken cachedToken;

    @Autowired
    public GmailApiEmailVerificationSender(
            @Value("${app.gmail.client-id:}") String clientId,
            @Value("${app.gmail.client-secret:}") String clientSecret,
            @Value("${app.gmail.refresh-token:}") String refreshToken,
            @Value("${app.gmail.from-email:}") String fromEmail,
            Clock clock) {
        this(clientId, clientSecret, refreshToken, fromEmail, clock, createClient());
    }

    GmailApiEmailVerificationSender(String clientId, String clientSecret, String refreshToken,
                                   String fromEmail, Clock clock, RestClient client) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.refreshToken = refreshToken;
        this.fromEmail = fromEmail;
        this.clock = clock;
        this.client = client;
    }

    private static RestClient createClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(HTTP_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(HTTP_TIMEOUT);
        return RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public void sendCode(String email, String code) {
        try {
            requireConfiguration();
            String rawMessage = buildMessage(email, code);
            AccessToken token = accessToken();
            try {
                sendMessage(rawMessage, token);
            } catch (RestClientResponseException exception) {
                if (exception.getStatusCode().value() != 401) {
                    throw exception;
                }
                // An explicit rejection can be retried once; uncertain sends must not be retried.
                token = tokenAfterRejection(token);
                try {
                    sendMessage(rawMessage, token);
                } catch (RestClientResponseException retryFailure) {
                    if (retryFailure.getStatusCode().value() == 401) {
                        invalidate(token);
                    }
                    throw retryFailure;
                }
            }
        } catch (EmailVerificationException exception) {
            throw exception;
        } catch (RuntimeException | MessagingException | IOException exception) {
            // Provider responses can contain credentials or addresses. Never attach/log the cause.
            throw unavailable();
        }
    }

    private void requireConfiguration() {
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()
                || refreshToken == null || refreshToken.isBlank() || fromEmail == null || fromEmail.isBlank()) {
            throw new IllegalStateException("Gmail configuration is missing");
        }
    }

    private String buildMessage(String email, String code) throws MessagingException, IOException {
        if (code == null || !code.matches("[0-9]{6}")) {
            throw new IllegalArgumentException("Invalid verification code");
        }
        InternetAddress from = singleAddress(fromEmail);
        InternetAddress recipient = singleAddress(email);
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        message.setFrom(from);
        message.setRecipient(Message.RecipientType.TO, recipient);
        message.setSubject("[Tripmate] 회원가입 이메일 인증번호", StandardCharsets.UTF_8.name());
        message.setText("Tripmate 회원가입 인증번호는 " + code + " 입니다.\n\n"
                + "이 인증번호는 발송 후 5분 동안 유효합니다.\n"
                + "인증을 요청한 브라우저에서 입력해 주세요. 다른 사람에게 알려주지 마세요.\n"
                + "직접 요청하지 않았다면 이 이메일을 무시해 주세요.", StandardCharsets.UTF_8.name());
        message.saveChanges();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        message.writeTo(output);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(output.toByteArray());
    }

    private static InternetAddress singleAddress(String email) throws MessagingException {
        if (email == null || email.isBlank() || email.length() > 254
                || email.indexOf('\r') >= 0 || email.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Invalid email address");
        }
        String address = email.trim();
        InternetAddress[] parsed = InternetAddress.parse(address, true);
        if (parsed.length != 1 || parsed[0].isGroup() || parsed[0].getPersonal() != null
                || !address.equals(parsed[0].getAddress()) || address.indexOf('@') < 1) {
            throw new IllegalArgumentException("A single email address is required");
        }
        parsed[0].validate();
        return parsed[0];
    }

    private synchronized AccessToken accessToken() {
        if (cachedToken == null || !clock.instant().isBefore(cachedToken.refreshAt)) {
            cachedToken = null;
            cachedToken = refreshAccessToken();
        }
        return cachedToken;
    }

    private synchronized AccessToken tokenAfterRejection(AccessToken rejected) {
        if (cachedToken == rejected) {
            cachedToken = null;
        }
        return accessToken();
    }

    private synchronized void invalidate(AccessToken rejected) {
        if (cachedToken == rejected) {
            cachedToken = null;
        }
    }

    private AccessToken refreshAccessToken() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("refresh_token", refreshToken);
        Instant requestedAt = clock.instant();
        Map<?, ?> response;
        try {
            response = client.post().uri(TOKEN_URI)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve().body(Map.class);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 400 && authorizationRejected(exception)) {
                log.warn("Gmail rejected the signup sender refresh token. Reauthorize the sender and update GMAIL_REFRESH_TOKEN.");
                throw new EmailVerificationException(HttpStatus.SERVICE_UNAVAILABLE,
                        "인증 이메일을 보낼 수 없습니다. 발송 계정의 재인증이 필요합니다. 관리자에게 문의해 주세요.", 60);
            }
            throw exception;
        }
        if (response == null || !(response.get("access_token") instanceof String token)
                || token.isBlank() || token.length() > 8192 || !token.matches("[A-Za-z0-9._~+/-]+=*")
                || !(response.get("token_type") instanceof String tokenType)
                || !"Bearer".equalsIgnoreCase(tokenType)
                || !(response.get("expires_in") instanceof Number number)) {
            throw new IllegalStateException("Invalid OAuth token response");
        }
        long lifetime = new BigDecimal(number.toString()).longValueExact();
        if (lifetime < 1 || lifetime > 86400 || !clock.instant().isBefore(requestedAt.plusSeconds(lifetime))) {
            throw new IllegalStateException("Invalid OAuth token lifetime");
        }
        long margin = Math.min(60, Math.max(1, lifetime / 10));
        return new AccessToken(token, requestedAt.plusSeconds(lifetime - margin));
    }

    private static boolean authorizationRejected(RestClientResponseException exception) {
        try {
            return "invalid_grant".equals(JSON.readTree(exception.getResponseBodyAsByteArray())
                    .path("error").asString(""));
        } catch (JacksonException malformed) {
            return false;
        }
    }

    private void sendMessage(String rawMessage, AccessToken token) {
        Map<?, ?> response = client.post().uri(SEND_URI)
                .headers(headers -> headers.setBearerAuth(token.value))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(Map.of("raw", rawMessage))
                .retrieve().body(Map.class);
        if (response == null || !(response.get("id") instanceof String messageId) || messageId.isBlank()) {
            throw new IllegalStateException("Invalid Gmail send response");
        }
    }

    private static EmailVerificationException unavailable() {
        return new EmailVerificationException(HttpStatus.SERVICE_UNAVAILABLE,
                "인증 이메일을 보낼 수 없습니다. 잠시 후 다시 시도하거나 관리자에게 문의해 주세요.", 60);
    }

    private static final class AccessToken {
        private final String value;
        private final Instant refreshAt;

        private AccessToken(String value, Instant refreshAt) {
            this.value = value;
            this.refreshAt = refreshAt;
        }
    }
}
