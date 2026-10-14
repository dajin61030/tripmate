package com.tripmate.member;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

/** Only fixed error identifiers leave the server; provider messages and tokens never do. */
public final class GoogleLoginFailureHandler implements AuthenticationFailureHandler {

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String result = "failed";
        if (exception instanceof OAuth2AuthenticationException oauthFailure) {
            result = switch (oauthFailure.getError().getErrorCode()) {
                case "social_email_conflict" -> "account_exists";
                case "social_email_unverified", "social_email_invalid" -> "email_unavailable";
                case "social_registration_conflict", "social_database_unavailable", "social_login_unavailable" -> "unavailable";
                default -> "failed";
            };
        }
        var session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
        }
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(request.getContextPath() + "/login?social_error=" + result);
    }
}
