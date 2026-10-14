package com.tripmate.member;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.web.WebAttributes;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleLoginFailureHandlerTest {
    private final GoogleLoginFailureHandler handler = new GoogleLoginFailureHandler();

    @Test
    void knownFailuresAreMappedToFixedLocalPathsWithoutSecrets() throws Exception {
        for (String[] example : new String[][]{
                {"social_email_conflict", "account_exists"},
                {"social_email_unverified", "email_unavailable"},
                {"social_email_invalid", "email_unavailable"},
                {"social_registration_conflict", "unavailable"},
                {"social_login_unavailable", "unavailable"},
                {"social_database_unavailable", "unavailable"},
                {"invalid_state_parameter", "failed"},
                {"<script>not-trusted</script>", "failed"}
        }) {
            var request = new MockHttpServletRequest();
            request.setContextPath("/tripmate");
            request.getSession().setAttribute(WebAttributes.AUTHENTICATION_EXCEPTION, "old-private-fixture");
            var response = new MockHttpServletResponse();
            handler.onAuthenticationFailure(request, response,
                    new OAuth2AuthenticationException(new OAuth2Error(example[0]), "private-fixture-provider-details"));
            assertThat(response.getRedirectedUrl()).isEqualTo("/tripmate/login?social_error=" + example[1]);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsString()).doesNotContain("private-fixture");
            assertThat(request.getSession().getAttribute(WebAttributes.AUTHENTICATION_EXCEPTION)).isNull();
        }
    }

    @Test
    void unexpectedAuthenticationFailuresDoNotCreateSessionsOrExposeCauses() throws Exception {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("private-fixture"));
        assertThat(response.getRedirectedUrl()).isEqualTo("/login?social_error=failed");
        assertThat(request.getSession(false)).isNull();
    }
}
