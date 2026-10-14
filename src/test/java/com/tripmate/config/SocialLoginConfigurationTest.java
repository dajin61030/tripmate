package com.tripmate.config;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationExchange;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationResponse;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SocialLoginConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(SocialLoginConfiguration.class)
            .withPropertyValues("app.google-login.enabled=false", "app.kakao-login.enabled=false", "app.naver-login.enabled=false");

    @Test
    void disabledProvidersNeedNoSecretsAndNoNetworkBeans() {
        context.withPropertyValues("app.kakao-login.client-id=<unused>", "app.naver-login.client-secret=<unused>")
                .run(app -> assertThat(app).hasNotFailed().doesNotHaveBean(ClientRegistrationRepository.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7})
    void everyEnabledCombinationHasOneRepositoryAndOnlyThoseProviders(int mask) {
        var runner = withFixtureCredentials(context);
        String[] providers = {"google", "kakao", "naver"};
        for (int i = 0; i < providers.length; i++) {
            runner = runner.withPropertyValues("app." + providers[i] + "-login.enabled=" + ((mask & (1 << i)) != 0));
        }
        runner.run(app -> {
            assertThat(app).hasNotFailed().hasSingleBean(ClientRegistrationRepository.class);
            var repository = app.getBean(ClientRegistrationRepository.class);
            for (int i = 0; i < providers.length; i++) {
                var registration = repository.findByRegistrationId(providers[i]);
                if ((mask & (1 << i)) == 0) {
                    assertThat(registration).isNull();
                } else {
                    assertThat(registration.getRedirectUri()).isEqualTo("{baseUrl}/login/oauth2/code/{registrationId}");
                    if (!providers[i].equals("google")) {
                        assertThat(registration.getClientAuthenticationMethod()).isEqualTo(ClientAuthenticationMethod.CLIENT_SECRET_POST);
                        if (registration.getScopes() != null) {
                            assertThat(registration.getScopes()).doesNotContain("openid", "email", "account_email");
                        }
                        assertThat(registration.getProviderDetails().getIssuerUri()).isNull();
                    }
                }
            }
            if (repository.findByRegistrationId("kakao") != null) {
                assertThat(repository.findByRegistrationId("kakao").getScopes()).containsExactly("profile_nickname");
            }
            if (repository.findByRegistrationId("naver") != null) {
                assertThat(repository.findByRegistrationId("naver").getScopes()).isNullOrEmpty();
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void enabledProviderRequiresItsOwnCredentialsWithoutEchoingAnyValue(String provider) {
        context.withPropertyValues("app." + provider + "-login.enabled=true").run(app -> {
            assertThat(app).hasFailed();
            assertThat(app.getStartupFailure()).hasRootCauseMessage(provider.toUpperCase() +
                    "_CLIENT_ID is missing or malformed. Enter the value without brackets or quotes.");
        });
        for (String bad : List.of("", "<synthetic-fixture>", "synthetic fixture", "synthetic;fixture")) {
            context.withPropertyValues("app." + provider + "-login.enabled=true",
                            "app." + provider + "-login.client-id=fixture-id",
                            "app." + provider + "-login.client-secret=" + bad).run(app -> {
                assertThat(app).hasFailed();
                assertThat(app.getStartupFailure()).hasRootCauseMessage(provider.toUpperCase() +
                        "_CLIENT_SECRET is missing or malformed. Enter the value without brackets or quotes.");
            });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"google", "kakao", "naver"})
    void tokenExchangeUsesFormPostAndOnlyNaverReceivesOriginalState(String provider) {
        withFixtureCredentials(context).withPropertyValues("app." + provider + "-login.enabled=true").run(app -> {
            var registration = app.getBean(ClientRegistrationRepository.class).findByRegistrationId(provider);
            var client = (RestClientAuthorizationCodeTokenResponseClient) app.getBean("socialAuthorizationCodeTokenResponseClient");
            RestClient.Builder builder = RestClient.builder()
                    .messageConverters(converters -> {
                        converters.clear();
                        converters.add(new FormHttpMessageConverter());
                        converters.add(new OAuth2AccessTokenResponseHttpMessageConverter());
                    }).defaultStatusHandler(new OAuth2ErrorResponseErrorHandler());
            var server = MockRestServiceServer.bindTo(builder).build();
            client.setRestClient(builder.build());
            String callback = "http://localhost:8080/login/oauth2/code/" + provider;
            var request = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(registration.getProviderDetails().getAuthorizationUri())
                    .clientId(registration.getClientId()).redirectUri(callback).state("original-session-state").build();
            var response = OAuth2AuthorizationResponse.success("fixture-code").redirectUri(callback)
                    .state("original-session-state").build();
            server.expect(requestTo(registration.getProviderDetails().getTokenUri()))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                    .andExpect(http -> {
                        Map<String, String> body = form(((MockClientHttpRequest) http).getBodyAsString());
                        assertThat(body).containsEntry("grant_type", "authorization_code")
                                .containsEntry("code", "fixture-code").containsEntry("redirect_uri", callback);
                        assertThat(http.getURI().getQuery()).isNull();
                        if (!provider.equals("google")) {
                            assertThat(body).containsEntry("client_id", registration.getClientId())
                                    .containsEntry("client_secret", registration.getClientSecret());
                            assertThat(http.getHeaders().getFirst("Authorization")).isNull();
                        }
                        if (provider.equals("naver")) {
                            assertThat(body).containsEntry("state", "original-session-state");
                        } else {
                            assertThat(body).doesNotContainKey("state");
                        }
                    }).andRespond(withSuccess("{\"access_token\":\"fixture-token\",\"token_type\":\"bearer\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
            var result = client.getTokenResponse(new OAuth2AuthorizationCodeGrantRequest(registration,
                    new OAuth2AuthorizationExchange(request, response)));
            assertThat(result.getAccessToken().getTokenValue()).isEqualTo("fixture-token");
            server.verify();
        });
    }

    private ApplicationContextRunner withFixtureCredentials(ApplicationContextRunner runner) {
        return runner.withPropertyValues("app.google-login.client-id=fixture.apps.googleusercontent.com",
                "app.google-login.client-secret=synthetic-google", "app.kakao-login.client-id=fixture-kakao",
                "app.kakao-login.client-secret=synthetic-kakao", "app.naver-login.client-id=fixture-naver",
                "app.naver-login.client-secret=synthetic-naver");
    }

    private static Map<String, String> form(String value) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String pair : value.split("&")) {
            String[] entry = pair.split("=", 2);
            result.put(URLDecoder.decode(entry[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(entry[1], StandardCharsets.UTF_8));
        }
        return result;
    }
}
