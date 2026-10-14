package com.tripmate.member;

import com.zaxxer.hikari.HikariDataSource;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real filters, state validation, user-info JSON parsing and DB transactions; no provider/RDS network calls. */
@SpringBootTest(properties = {
        "spring.config.import=", "app.google-login.enabled=false",
        "app.kakao-login.enabled=true", "app.kakao-login.client-id=fixture-kakao-id",
        "app.kakao-login.client-secret=synthetic-kakao-secret", "app.naver-login.enabled=true",
        "app.naver-login.client-id=fixture-naver-id", "app.naver-login.client-secret=synthetic-naver-secret",
        "spring.datasource.url=" + SocialLoginProtocolIntegrationTest.H2_URL,
        "spring.datasource.hikari.jdbc-url=" + SocialLoginProtocolIntegrationTest.H2_URL,
        "spring.datasource.type=com.zaxxer.hikari.HikariDataSource", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:auth-test-schema.sql"
})
@AutoConfigureMockMvc
@Import(SocialLoginProtocolIntegrationTest.H2Guard.class)
class SocialLoginProtocolIntegrationTest {
    static final String H2_URL = "jdbc:h2:mem:tripmate-social-protocol;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired OAuth2SocialAccountService accountService;
    @MockitoBean SocialOAuth2UserService userService;
    @MockitoBean EmailVerificationSender emailSender;
    @MockitoBean(name = "socialAuthorizationCodeTokenResponseClient")
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenClient;
    private MockRestServiceServer userInfoServer;

    @BeforeEach
    void isolateDatabaseAndOnlyReplaceExternalTransport() {
        requireH2(dataSource);
        jdbc.update("DELETE FROM social_account");
        jdbc.update("DELETE FROM member");
        var transport = new RestTemplate();
        transport.setErrorHandler(new OAuth2ErrorResponseErrorHandler());
        userInfoServer = MockRestServiceServer.bindTo(transport).build();
        var delegate = new DefaultOAuth2UserService();
        delegate.setRestOperations(transport);
        var realService = new SocialOAuth2UserService(accountService, delegate);
        when(userService.loadUser(any())).thenAnswer(invocation -> realService.loadUser(invocation.getArgument(0)));
        when(tokenClient.getTokenResponse(any())).thenAnswer(invocation -> {
            OAuth2AuthorizationCodeGrantRequest request = invocation.getArgument(0);
            return OAuth2AccessTokenResponse.withToken("fixture-access-" + request.getClientRegistration().getRegistrationId())
                    .tokenType(OAuth2AccessToken.TokenType.BEARER).expiresIn(300)
                    .scopes(request.getClientRegistration().getScopes()).build();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void authorizationRedirectRequestsOnlyMinimalIdentityAndHasState(String provider) throws Exception {
        MvcResult result = start(provider);
        assertThat(result.getResponse().getRedirectedUrl()).startsWith(provider.equals("kakao")
                ? "https://kauth.kakao.com/oauth/authorize?" : "https://nid.naver.com/oauth2.0/authorize?")
                .doesNotContain("client_secret", "synthetic", "access_token", "openid", "account_email", "gmail");
        assertThat(query(result, "state")).isNotBlank();
        assertThat(query(result, "redirect_uri")).isEqualTo("http://localhost/login/oauth2/code/" + provider);
        if (provider.equals("kakao")) assertThat(query(result, "scope")).isEqualTo("profile_nickname");
        else assertThat(query(result, "scope")).isNull();
        verifyNoInteractions(tokenClient, userService, emailSender);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void unsolicitedOrWrongStateCannotExchangeCodeOrProvisionMember(String provider) throws Exception {
        mvc.perform(get(callback(provider)).param("code", "fixture-code").param("state", "unsolicited"))
                .andExpect(redirectedUrl("/login?social_error=failed")).andExpect(unauthenticated());
        MvcResult result = start(provider);
        mvc.perform(get(callback(provider)).session(session(result)).param("code", "fixture-code").param("state", "wrong"))
                .andExpect(redirectedUrl("/login?social_error=failed")).andExpect(unauthenticated());
        assertThat(memberCount()).isZero();
        verifyNoInteractions(tokenClient, userService, emailSender);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void successfulCallbackCreatesOneMemberAndReusesItAfterSecureLogout(String provider) throws Exception {
        expectProfile(provider, validProfile(provider));
        MvcResult result = start(provider);
        MockHttpSession session = session(result);
        String originalId = session.getId();
        complete(provider, result).andExpect(redirectedUrl("/account")).andExpect(authenticated());
        assertThat(session.getId()).isNotEqualTo(originalId);
        assertThat(memberCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT email FROM member", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT password FROM member", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT provider FROM social_account", String.class)).isEqualTo(provider);
        mvc.perform(get("/account").session(session)).andExpect(status().isOk())
                .andExpect(model().attribute("profileNickname", "테스트여행자"))
                .andExpect(model().attribute("profileProviderName", provider.equals("kakao") ? "카카오" : "네이버"));
        mvc.perform(post("/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").with(csrf()).session(session))
                .andExpect(redirectedUrl("/login?logout")).andExpect(unauthenticated());
        assertThat(session.isInvalid()).isTrue();
        userInfoServer.verify();
        userInfoServer.reset();
        expectProfile(provider, validProfile(provider));
        complete(provider, start(provider)).andExpect(authenticated()).andExpect(redirectedUrl("/account"));
        assertThat(memberCount()).isEqualTo(1);
        userInfoServer.verify();
        verifyNoInteractions(emailSender);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void userCancellingConsentDoesNotWriteMembersOrExposeProviderError(String provider) throws Exception {
        MvcResult result = start(provider);
        mvc.perform(get(callback(provider)).session(session(result)).param("state", query(result, "state"))
                        .param("error", "access_denied").param("error_description", "sensitive-provider-description"))
                .andExpect(redirectedUrl("/login?social_error=failed")).andExpect(unauthenticated())
                .andExpect(header().string("Cache-Control", "no-store"));
        verifyNoInteractions(tokenClient, userService, emailSender);
        assertThat(memberCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void malformedSuccessfulUserInfoCannotAuthenticate(String provider) throws Exception {
        List<String> profiles = provider.equals("kakao")
                ? List.of("{}", "{\"id\":0}", "{\"id\":1.5}", "{\"id\":\"12345\"}", "{\"id\":12345,\"kakao_account\":[]}")
                : List.of("{}", "{\"resultcode\":\"99\",\"response\":{\"id\":\"valid-id\"}}",
                        "{\"resultcode\":\"00\",\"response\":[]}", "{\"resultcode\":\"00\",\"response\":{}}",
                        "{\"resultcode\":\"00\",\"response\":{\"id\":12345}}");
        for (String profile : profiles) {
            userInfoServer.reset();
            expectProfile(provider, profile);
            complete(provider, start(provider)).andExpect(redirectedUrl("/login?social_error=failed"))
                    .andExpect(unauthenticated());
            assertThat(memberCount()).isZero();
            userInfoServer.verify();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void providerHttpErrorIsNotReturnedToBrowser(String provider) throws Exception {
        userInfoServer.expect(requestTo(userInfoUri(provider))).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"invalid_token\",\"error_description\":\"sensitive-fixture\"}"));
        complete(provider, start(provider)).andExpect(redirectedUrl("/login?social_error=failed"))
                .andExpect(unauthenticated());
        assertThat(memberCount()).isZero();
        userInfoServer.verify();
    }

    @Test
    void identicalIdsAtDifferentProvidersDoNotMergeOrClaimExistingEmail() throws Exception {
        jdbc.update("INSERT INTO member(email,password,nickname) VALUES(?,?,?)", "existing@example.com", "fixture-hash", "기존회원");
        for (String provider : List.of("kakao", "naver")) {
            userInfoServer.reset();
            expectProfile(provider, provider.equals("kakao") ? "{\"id\":12345,\"kakao_account\":{\"email\":\"existing@example.com\"}}"
                    : "{\"resultcode\":\"00\",\"response\":{\"id\":\"12345\",\"email\":\"existing@example.com\"}}");
            complete(provider, start(provider)).andExpect(authenticated());
            userInfoServer.verify();
        }
        assertThat(memberCount()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT member_id) FROM social_account", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE email IS NULL AND password IS NULL", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT nickname FROM member WHERE email='existing@example.com'", String.class)).isEqualTo("기존회원");
    }

    private void expectProfile(String provider, String json) {
        userInfoServer.expect(requestTo(userInfoUri(provider))).andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer fixture-access-" + provider))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    private String validProfile(String provider) {
        return provider.equals("kakao") ? "{\"id\":12345,\"kakao_account\":{\"profile\":{\"nickname\":\"테스트여행자\"}}}"
                : "{\"resultcode\":\"00\",\"response\":{\"id\":\"Case+Sensitive/ID=\",\"nickname\":\"테스트여행자\"}}";
    }

    private String userInfoUri(String provider) {
        return provider.equals("kakao") ? "https://kapi.kakao.com/v2/user/me" : "https://openapi.naver.com/v1/nid/me";
    }

    private MvcResult start(String provider) throws Exception {
        return mvc.perform(get("/oauth2/authorization/" + provider)).andExpect(status().is3xxRedirection()).andReturn();
    }

    private ResultActions complete(String provider, MvcResult result) throws Exception {
        return mvc.perform(get(callback(provider)).session(session(result)).param("code", "fixture-code")
                .param("state", query(result, "state")));
    }

    private String callback(String provider) { return "/login/oauth2/code/" + provider; }
    private MockHttpSession session(MvcResult result) { return (MockHttpSession) result.getRequest().getSession(false); }
    private long memberCount() { return jdbc.queryForObject("SELECT COUNT(*) FROM member", Long.class); }

    private String query(MvcResult result, String name) {
        String value = UriComponentsBuilder.fromUriString(result.getResponse().getRedirectedUrl()).build().getQueryParams().getFirst(name);
        return value == null ? null : URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static void requireH2(Object value) {
        if (!(value instanceof HikariDataSource dataSource) || !H2_URL.equals(dataSource.getJdbcUrl())
                || !"org.h2.Driver".equals(dataSource.getDriverClassName())) {
            throw new IllegalStateException("This test must only access its isolated in-memory H2 database.");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class H2Guard {
        @Bean static BeanPostProcessor rejectExternalDatabaseBeforeInitialization() {
            return new BeanPostProcessor() {
                @Override public Object postProcessBeforeInitialization(Object bean, String name) {
                    if (bean instanceof DataSource) requireH2(bean);
                    return bean;
                }
            };
        }
    }
}
