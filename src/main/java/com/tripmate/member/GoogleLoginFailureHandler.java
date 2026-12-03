package com.tripmate.member;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

/** Only fixed error identifiers leave the server; provider messages and tokens never do. */
public final class GoogleLoginFailureHandler implements AuthenticationFailureHandler {
    private static final Logger log = LoggerFactory.getLogger(GoogleLoginFailureHandler.class);
    private static final Pattern KAKAO_ERROR = Pattern.compile("\\bKOE[0-9]{3}\\b");

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String result = "failed";
        if (exception instanceof OAuth2AuthenticationException oauthFailure) {
            String errorCode = oauthFailure.getError().getErrorCode();
            result = switch (errorCode) {
                case "social_email_conflict" -> "account_exists";
                case "social_email_unverified", "social_email_invalid" -> "email_unavailable";
                case "social_registration_conflict", "social_database_unavailable", "social_login_unavailable" -> "unavailable";
                default -> "failed";
            };
            String reason = switch (errorCode) {
                case "access_denied", "authorization_request_not_found", "invalid_state_parameter",
                     "invalid_grant", "invalid_client", "invalid_token_response",
                     "invalid_user_info_response", "social_invalid_identity",
                     "social_email_conflict", "social_email_unverified", "social_email_invalid",
                     "social_registration_conflict", "social_database_unavailable",
                     "social_login_unavailable" -> errorCode;
                default -> "other_oauth_error";
            };
            String provider = switch (request.getServletPath()) {
                case "/login/oauth2/code/kakao" -> "kakao";
                case "/login/oauth2/code/naver" -> "naver";
                case "/login/oauth2/code/google" -> "google";
                default -> "unknown";
            };
            String providerCode = "-";
            if ("kakao".equals(provider)) {
                for (Throwable cause = oauthFailure; cause != null; cause = cause.getCause()) {
                    String message = cause.getMessage();
                    if (message == null) continue;
                    var match = KAKAO_ERROR.matcher(message);
                    if (match.find()) {
                        providerCode = match.group();
                        break;
                    }
                }
            }
            log.warn("Social login failed: provider={}, reason={}, providerCode={}", provider, reason, providerCode);
        }
        var session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
        }
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(request.getContextPath() + "/login?social_error=" + result);
    }
}
