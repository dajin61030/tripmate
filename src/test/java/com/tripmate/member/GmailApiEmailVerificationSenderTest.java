package com.tripmate.member;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class GmailApiEmailVerificationSenderTest {
    private static final String CLIENT_ID = "test-client.apps.googleusercontent.com";
    private static final String CLIENT_SECRET = "secret+/=&";
    private static final String REFRESH_TOKEN = "refresh+/=&";
    private final MutableClock clock = new MutableClock();
    private MockRestServiceServer server;
    private RestClient client;
    private GmailApiEmailVerificationSender sender;

    @BeforeEach
    void setup() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = builder.build();
        sender = sender("sender@gmail.com");
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void exchangesRefreshTokenInFormBodyAndSendsUtf8MimeToNonGmailRecipient(CapturedOutput output) {
        expectToken("token-one", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-one"))
                .andExpect(request -> {
                    assertThat(request.getURI().getRawQuery()).isNull();
                    String body = ((MockClientHttpRequest) request).getBodyAsString();
                    String raw = JsonMapper.builder().build().readTree(body).get("raw").asText();
                    assertThat(raw).doesNotContain("+", "/", "=");
                    try {
                        MimeMessage mail = new MimeMessage(Session.getInstance(new Properties()),
                                new ByteArrayInputStream(Base64.getUrlDecoder().decode(raw)));
                        assertThat(mail.getFrom()).hasSize(1);
                        assertThat(((InternetAddress) mail.getFrom()[0]).getAddress()).isEqualTo("sender@gmail.com");
                        assertThat(mail.getRecipients(Message.RecipientType.TO)).hasSize(1);
                        assertThat(((InternetAddress) mail.getRecipients(Message.RecipientType.TO)[0]).getAddress())
                                .isEqualTo("member@naver.com");
                        assertThat(mail.getRecipients(Message.RecipientType.CC)).isNull();
                        assertThat(mail.getRecipients(Message.RecipientType.BCC)).isNull();
                        assertThat(mail.getSubject()).isEqualTo("[Tripmate] 회원가입 이메일 인증번호");
                        assertThat(mail.getContentType().toLowerCase()).contains("text/plain", "utf-8");
                        assertThat((String) mail.getContent()).contains("123456", "5분", "직접 요청하지 않았다면");
                    } catch (Exception exception) {
                        throw new AssertionError("Expected a valid UTF-8 MIME email", exception);
                    }
                }).andRespond(withSuccess("{\"id\":\"sent-1\"}", MediaType.APPLICATION_JSON));
        sender.sendCode("member@naver.com", "123456");
        assertThat(output.getAll()).doesNotContain(CLIENT_SECRET, REFRESH_TOKEN, "token-one", "123456");
    }

    @Test
    void reusesCachedAccessTokenUntilItsSafetyMarginThenRefreshes() {
        expectToken("token-one", 3600);
        expectSend("token-one");
        expectSend("token-one");
        expectToken("token-two", 3600);
        expectSend("token-two");
        sender.sendCode("member@example.com", "123456");
        clock.advance(3539);
        sender.sendCode("member@example.com", "123456");
        clock.advance(1);
        sender.sendCode("member@example.com", "123456");
    }

    @Test
    void computesExpiryFromRequestStartNotSlowResponseCompletion() {
        server.expect(requestTo(GmailApiEmailVerificationSender.TOKEN_URI)).andRespond(request -> {
            clock.advance(20);
            return withSuccess(tokenJson("token-one", 120), MediaType.APPLICATION_JSON).createResponse(request);
        });
        expectSend("token-one");
        expectToken("token-two", 3600);
        expectSend("token-two");
        sender.sendCode("member@example.com", "123456");
        clock.advance(88); // 120 second lifetime minus a 12 second margin, measured from request start.
        sender.sendCode("member@example.com", "123456");
    }

    @Test
    void rejectsTokenAlreadyExpiredDuringTheRefreshRequest() {
        server.expect(requestTo(GmailApiEmailVerificationSender.TOKEN_URI)).andRespond(request -> {
            clock.advance(5);
            return withSuccess(tokenJson("token-one", 5), MediaType.APPLICATION_JSON).createResponse(request);
        });
        assertUnavailable(() -> sender.sendCode("member@example.com", "123456"));
    }

    @Test
    void refreshesAndRetriesOnceAfterExplicitUnauthorizedResponse() {
        expectToken("token-one", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-one"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        expectToken("token-two", 3600);
        expectSend("token-two");
        expectSend("token-two");
        sender.sendCode("member@example.com", "123456");
        sender.sendCode("member@example.com", "123456");
    }

    @Test
    void stopsAfterOneUnauthorizedRetryAndDiscardsRejectedToken() {
        expectToken("token-one", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        expectToken("token-two", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        expectToken("token-three", 3600);
        expectSend("token-three");
        assertUnavailable(() -> sender.sendCode("member@example.com", "123456"));
        sender.sendCode("member@example.com", "123456");
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 403, 429, 500, 503})
    void doesNotRetryRejectedOrUncertainSendFailures(int status) {
        expectToken("token-one", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body("sensitive provider response"));
        assertUnavailable(() -> sender.sendCode("member@example.com", "123456"));
    }

    @Test
    void doesNotRetryOnSendTimeoutAndDoesNotExposeProviderDetails(CapturedOutput output) {
        expectToken("token-one", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI)).andRespond(request -> {
            throw new IOException("request timed out: " + CLIENT_SECRET + " " + REFRESH_TOKEN + " token-one");
        });
        assertUnavailable(() -> sender.sendCode("member@example.com", "123456"));
        assertThat(output.getAll()).doesNotContain(CLIENT_SECRET, REFRESH_TOKEN, "token-one", "123456");
    }

    @Test
    void invalidGrantFailsClosedWithoutSendingOrExposingTokens(CapturedOutput output) {
        server.expect(requestTo(GmailApiEmailVerificationSender.TOKEN_URI)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_grant\",\"error_description\":\"revoked " + REFRESH_TOKEN + "\"}"));
        assertThatThrownBy(() -> sender.sendCode("member@example.com", "123456"))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(exception.getRetryAfterSeconds()).isEqualTo(60);
                    assertThat(exception.getMessage()).contains("발송 계정의 재인증이 필요합니다")
                            .doesNotContain(CLIENT_SECRET, REFRESH_TOKEN, "invalid_grant");
                    assertThat(exception.getCause()).isNull();
                });
        assertThat(output.getAll()).doesNotContain(CLIENT_SECRET, REFRESH_TOKEN, "invalid_grant");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "null", "not-json", "{\"access_token\":\"token\",\"expires_in\":3600}",
            "{\"access_token\":\"token\",\"token_type\":\"Basic\",\"expires_in\":3600}",
            "{\"access_token\":\"\",\"token_type\":\"Bearer\",\"expires_in\":3600}",
            "{\"access_token\":\"token\\r\\nHeader: bad\",\"token_type\":\"Bearer\",\"expires_in\":3600}",
            "{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":\"3600\"}",
            "{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":0}",
            "{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":-1}",
            "{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":0.5}",
            "{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":86401}"
    })
    void rejectsMalformedTokenResponsesBeforeSending(String body) {
        server.expect(requestTo(GmailApiEmailVerificationSender.TOKEN_URI))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        assertUnavailable(() -> sender.sendCode("member@example.com", "123456"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "not-json", "{\"id\":\"\"}"})
    void malformedSendSuccessFailsClosedWithoutRetry(String body) {
        expectToken("token-one", 3600);
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        assertUnavailable(() -> sender.sendCode("member@example.com", "123456"));
    }

    @Test
    void missingCredentialsFailClosedWithoutHttpRequests() {
        assertUnavailable(() -> new GmailApiEmailVerificationSender("", CLIENT_SECRET, REFRESH_TOKEN,
                "sender@gmail.com", clock, client).sendCode("member@example.com", "123456"));
        assertUnavailable(() -> new GmailApiEmailVerificationSender(CLIENT_ID, "", REFRESH_TOKEN,
                "sender@gmail.com", clock, client).sendCode("member@example.com", "123456"));
        assertUnavailable(() -> new GmailApiEmailVerificationSender(CLIENT_ID, CLIENT_SECRET, "",
                "sender@gmail.com", clock, client).sendCode("member@example.com", "123456"));
        assertUnavailable(() -> sender("").sendCode("member@example.com", "123456"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not-an-address", "a@example.com,b@example.com", "Person <a@example.com>",
            "a@example.com\r\nBcc: injected@example.com", "group:a@example.com;"})
    void rejectsInvalidOrMultipleRecipientsWithoutHttpRequests(String email) {
        assertUnavailable(() -> sender.sendCode(email, "123456"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-address", "a@example.com,b@example.com", "Person <a@example.com>",
            "a@example.com\r\nBcc: injected@example.com", "group:a@example.com;"})
    void rejectsInvalidOrMultipleFromAddressesWithoutHttpRequests(String from) {
        assertUnavailable(() -> sender(from).sendCode("member@example.com", "123456"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345", "1234567", "abcdef", "１２３４５６", "123456\r\nBcc: a@example.com"})
    void acceptsOnlySixAsciiDigitsWithoutHttpRequests(String code) {
        assertUnavailable(() -> sender.sendCode("member@example.com", code));
    }

    @Test
    void concurrentSendsShareOneRefreshRequest() throws Exception {
        int sendCount = 8;
        AtomicInteger refreshes = new AtomicInteger();
        server.expect(requestTo(GmailApiEmailVerificationSender.TOKEN_URI)).andRespond(request -> {
            refreshes.incrementAndGet();
            return withSuccess(tokenJson("token-one", 3600), MediaType.APPLICATION_JSON).createResponse(request);
        });
        server.expect(times(sendCount), requestTo(GmailApiEmailVerificationSender.SEND_URI))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-one"))
                .andRespond(withSuccess("{\"id\":\"sent\"}", MediaType.APPLICATION_JSON));
        CountDownLatch ready = new CountDownLatch(sendCount);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(sendCount)) {
            var tasks = new ArrayList<Future<?>>();
            for (int index = 0; index < sendCount; index++) {
                tasks.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                    sender.sendCode("member@example.com", "123456");
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> task : tasks) {
                task.get(10, TimeUnit.SECONDS);
            }
        }
        assertThat(refreshes).hasValue(1);
    }

    private GmailApiEmailVerificationSender sender(String from) {
        return new GmailApiEmailVerificationSender(CLIENT_ID, CLIENT_SECRET, REFRESH_TOKEN, from, clock, client);
    }

    private void expectToken(String token, int expiresIn) {
        server.expect(requestTo(GmailApiEmailVerificationSender.TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    assertThat(request.getURI().getRawQuery()).isNull();
                    assertThat(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION)).isNull();
                    assertThat(request.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED)).isTrue();
                    Map<String, String> values = form(((MockClientHttpRequest) request).getBodyAsString());
                    assertThat(values).containsExactlyInAnyOrderEntriesOf(Map.of(
                            "grant_type", "refresh_token", "client_id", CLIENT_ID,
                            "client_secret", CLIENT_SECRET, "refresh_token", REFRESH_TOKEN));
                }).andRespond(withSuccess(tokenJson(token, expiresIn), MediaType.APPLICATION_JSON));
    }

    private void expectSend(String token) {
        server.expect(requestTo(GmailApiEmailVerificationSender.SEND_URI))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andRespond(withSuccess("{\"id\":\"sent\"}", MediaType.APPLICATION_JSON));
    }

    private static String tokenJson(String token, int expiresIn) {
        return "{\"access_token\":\"" + token + "\",\"token_type\":\"Bearer\",\"expires_in\":" + expiresIn + "}";
    }

    private static Map<String, String> form(String body) {
        Map<String, String> values = new HashMap<>();
        for (String entry : body.split("&")) {
            String[] pair = entry.split("=", 2);
            values.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
        }
        return values;
    }

    private static void assertUnavailable(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(EmailVerificationException.class, exception -> {
            assertThat(exception.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(exception.getRetryAfterSeconds()).isEqualTo(60);
            assertThat(exception.getMessage()).contains("인증 이메일을 보낼 수 없습니다.")
                    .doesNotContain(CLIENT_SECRET, REFRESH_TOKEN, "token-one", "sensitive", "invalid_grant");
            assertThat(exception.getCause()).isNull();
        });
    }

    private static final class MutableClock extends Clock {
        private volatile Instant now = Instant.parse("2026-10-14T00:00:00Z");

        void advance(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
