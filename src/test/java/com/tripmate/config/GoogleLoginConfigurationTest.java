package com.tripmate.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleLoginConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(SocialLoginConfiguration.class)
            .withPropertyValues("app.kakao-login.enabled=false", "app.naver-login.enabled=false");

    @Test
    void disabledByDefaultWithoutAnyGoogleCredentials() {
        context.run(app -> assertThat(app).hasNotFailed().doesNotHaveBean(ClientRegistrationRepository.class));
    }

    @Test
    void disabledIgnoresEvenMalformedGoogleSettings() {
        context.withPropertyValues("app.google-login.enabled=false", "app.google-login.client-id=<unused>")
                .run(app -> assertThat(app).hasNotFailed().doesNotHaveBean(ClientRegistrationRepository.class));
    }

    @Test
    void enabledRegistrationRequestsIdentityOnlyAndUsesTheStandardCallback() {
        context.withPropertyValues("app.google-login.enabled=true",
                        "app.google-login.client-id=test-only.apps.googleusercontent.com",
                        "app.google-login.client-secret=synthetic-test-secret")
                .run(app -> {
                    assertThat(app).hasNotFailed().hasSingleBean(ClientRegistrationRepository.class);
                    var registration = app.getBean(ClientRegistrationRepository.class).findByRegistrationId("google");
                    assertThat(registration.getScopes()).containsExactlyInAnyOrder("openid", "email", "profile");
                    assertThat(registration.getRedirectUri()).isEqualTo("{baseUrl}/login/oauth2/code/{registrationId}");
                    assertThat(registration.getProviderDetails().getAuthorizationUri())
                            .isEqualTo("https://accounts.google.com/o/oauth2/v2/auth");
                    assertThat(registration.getProviderDetails().getIssuerUri()).isEqualTo("https://accounts.google.com");
                });
    }

    @Test
    void missingCredentialsFailWithInstructionsInsteadOfEchoingValues() {
        context.withPropertyValues("app.google-login.enabled=true").run(app -> {
            assertThat(app).hasFailed();
            assertThat(app.getStartupFailure()).hasRootCauseMessage(
                    "GOOGLE_CLIENT_ID is missing or malformed. Enter the value without brackets or quotes.");
        });
    }

    @Test
    void angleBracketPlaceholderAndInvalidClientIdAreRejected() {
        for (String value : new String[]{"<test.apps.googleusercontent.com>", "test-client-id",
                "test value.apps.googleusercontent.com", "test\t.apps.googleusercontent.com"}) {
            context.withPropertyValues("app.google-login.enabled=true", "app.google-login.client-id=" + value,
                            "app.google-login.client-secret=synthetic-test-secret")
                    .run(app -> assertThat(app).hasFailed());
        }
    }

    @Test
    void missingOrMalformedSecretNeverAppearsInStartupError() {
        for (String value : new String[]{"", "<private-fixture-secret>", "private fixture", "private;fixture"}) {
            context.withPropertyValues("app.google-login.enabled=true",
                            "app.google-login.client-id=test-only.apps.googleusercontent.com",
                            "app.google-login.client-secret=" + value)
                    .run(app -> {
                        assertThat(app).hasFailed();
                        assertThat(app.getStartupFailure()).hasRootCauseMessage(
                                "GOOGLE_CLIENT_SECRET is missing or malformed. Enter the value without brackets or quotes.");
                    });
        }
    }
}
