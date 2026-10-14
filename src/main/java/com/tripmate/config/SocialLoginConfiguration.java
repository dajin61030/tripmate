package com.tripmate.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.util.LinkedMultiValueMap;

/** Login credentials are separate from the Gmail mail-sending credentials. */
@Configuration(proxyBeanMethods = false)
@Conditional(SocialLoginConfiguration.AnySocialLoginEnabled.class)
public class SocialLoginConfiguration {
    private static final String CALLBACK = "{baseUrl}/login/oauth2/code/{registrationId}";

    @Bean
    ClientRegistrationRepository socialLoginClientRegistrationRepository(Environment environment) {
        List<ClientRegistration> registrations = new ArrayList<>();
        if (enabled(environment, "google")) {
            String id = credential(environment, "google", "client-id", "GOOGLE_CLIENT_ID");
            String secret = credential(environment, "google", "client-secret", "GOOGLE_CLIENT_SECRET");
            if (!id.endsWith(".apps.googleusercontent.com")) {
                throw new IllegalStateException("GOOGLE_CLIENT_ID must be a Google OAuth client ID.");
            }
            registrations.add(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId(id).clientSecret(secret).scope("openid", "profile", "email")
                    .redirectUri(CALLBACK).build());
        }
        if (enabled(environment, "kakao")) {
            registrations.add(oauthClient("kakao", "카카오",
                    credential(environment, "kakao", "client-id", "KAKAO_CLIENT_ID"),
                    credential(environment, "kakao", "client-secret", "KAKAO_CLIENT_SECRET"))
                    .authorizationUri("https://kauth.kakao.com/oauth/authorize")
                    .tokenUri("https://kauth.kakao.com/oauth/token")
                    .userInfoUri("https://kapi.kakao.com/v2/user/me")
                    .userNameAttributeName("id").scope("profile_nickname").build());
        }
        if (enabled(environment, "naver")) {
            registrations.add(oauthClient("naver", "네이버",
                    credential(environment, "naver", "client-id", "NAVER_CLIENT_ID"),
                    credential(environment, "naver", "client-secret", "NAVER_CLIENT_SECRET"))
                    .authorizationUri("https://nid.naver.com/oauth2.0/authorize")
                    .tokenUri("https://nid.naver.com/oauth2.0/token")
                    .userInfoUri("https://openapi.naver.com/v1/nid/me")
                    // Naver returns the user ID inside response; the custom service validates and extracts it.
                    .userNameAttributeName("response").build());
        }
        return new InMemoryClientRegistrationRepository(registrations);
    }

    private static ClientRegistration.Builder oauthClient(String provider, String name, String id, String secret) {
        return ClientRegistration.withRegistrationId(provider).clientName(name).clientId(id).clientSecret(secret)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).redirectUri(CALLBACK);
    }

    @Bean
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> socialAuthorizationCodeTokenResponseClient() {
        var client = new RestClientAuthorizationCodeTokenResponseClient();
        client.addParametersConverter(request -> {
            var parameters = new LinkedMultiValueMap<String, String>();
            if ("naver".equals(request.getClientRegistration().getRegistrationId())) {
                // Spring already validated callback state. Send the original session-bound value, not raw input.
                parameters.set("state", request.getAuthorizationExchange().getAuthorizationRequest().getState());
            }
            return parameters;
        });
        return client;
    }

    private static boolean enabled(Environment environment, String provider) {
        return environment.getProperty("app." + provider + "-login.enabled", Boolean.class, false);
    }

    private static String credential(Environment environment, String provider, String key, String variable) {
        String value = environment.getProperty("app." + provider + "-login." + key, "");
        if (value.isBlank() || value.codePoints().anyMatch(Character::isWhitespace)
                || value.indexOf('<') >= 0 || value.indexOf('>') >= 0
                || value.indexOf('"') >= 0 || value.indexOf(';') >= 0) {
            throw new IllegalStateException(variable + " is missing or malformed. Enter the value without brackets or quotes.");
        }
        return value;
    }

    static class AnySocialLoginEnabled extends AnyNestedCondition {
        AnySocialLoginEnabled() { super(ConfigurationPhase.REGISTER_BEAN); }

        @ConditionalOnProperty(name = "app.google-login.enabled", havingValue = "true")
        static class GoogleEnabled { }

        @ConditionalOnProperty(name = "app.kakao-login.enabled", havingValue = "true")
        static class KakaoEnabled { }

        @ConditionalOnProperty(name = "app.naver-login.enabled", havingValue = "true")
        static class NaverEnabled { }
    }
}
