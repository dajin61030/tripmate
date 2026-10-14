package com.tripmate.member;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real OAuth filter, state/nonce validation and local RSA signatures; no Google HTTP calls or shared DB. */
@SpringBootTest(properties = {
        "spring.config.import=",
        "app.google-login.enabled=true",
        "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "app.google-login.client-id=protocol-fixture.apps.googleusercontent.com",
        "app.google-login.client-secret=synthetic-protocol-secret",
        "spring.datasource.url=jdbc:h2:mem:tripmate-google-protocol;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:auth-test-schema.sql"
})
@AutoConfigureMockMvc
@Import(GoogleLoginProtocolIntegrationTest.LocalGoogle.class)
class GoogleLoginProtocolIntegrationTest {
    private static final String ISSUER = "https://accounts.google.com";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired GoogleSocialAccountService accountService;
    @Autowired TokenEndpoint tokenEndpoint;
    @MockitoBean GoogleMemberOidcUserService oidcUserService;
    @MockitoBean(name = "socialAuthorizationCodeTokenResponseClient")
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenResponseClient;
    @MockitoBean EmailVerificationSender emailSender;

    @BeforeEach
    void isolateFixturesAndReplaceOnlyRemoteEndpoints() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getURL()).startsWith("jdbc:h2:mem:tripmate-google-protocol");
        }
        jdbc.update("DELETE FROM social_account");
        jdbc.update("DELETE FROM member");
        tokenEndpoint.mode = "valid";
        tokenEndpoint.calls.set(0);
        when(tokenResponseClient.getTokenResponse(any())).thenAnswer(invocation -> tokenEndpoint.response(invocation.getArgument(0)));
        // The real custom user service still runs; its HTTP userinfo delegate alone is replaced.
        var service = new GoogleMemberOidcUserService(accountService, request ->
                new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_USER")), request.getIdToken()));
        when(oidcUserService.loadUser(any())).thenAnswer(invocation ->
                service.loadUser(invocation.getArgument(0, OidcUserRequest.class)));
    }

    @Test
    void authorizationRequestsOnlyLoginScopesWithStateAndNonce() throws Exception {
        MvcResult result = start();
        String location = result.getResponse().getRedirectedUrl();
        assertThat(location).startsWith("https://accounts.google.com/o/oauth2/v2/auth?");
        assertThat(query(result, "scope").split(" ")).containsExactlyInAnyOrder("openid", "profile", "email");
        assertThat(query(result, "state")).isNotBlank();
        assertThat(query(result, "nonce")).isNotBlank();
        assertThat(query(result, "redirect_uri")).isEqualTo("http://localhost/login/oauth2/code/google");
        assertThat(location).doesNotContain("gmail.send", "synthetic-protocol-secret", "refresh_token");
        assertThat(tokenEndpoint.calls).hasValue(0);
        verifyNoInteractions(oidcUserService, emailSender);
    }

    @Test
    void unsolicitedAndWrongStateCallbacksFailBeforeTokenExchangeOrDatabaseWrites() throws Exception {
        mvc.perform(get("/login/oauth2/code/google").param("code", "fixture-code").param("state", "unsolicited"))
                .andExpect(redirectedUrl("/login?social_error=failed")).andExpect(unauthenticated());
        MvcResult result = start();
        mvc.perform(get("/login/oauth2/code/google").session(session(result))
                        .param("code", "fixture-code").param("state", "wrong-state"))
                .andExpect(redirectedUrl("/login?social_error=failed")).andExpect(unauthenticated());
        assertThat(tokenEndpoint.calls).hasValue(0);
        assertThat(memberCount()).isZero();
        verifyNoInteractions(oidcUserService, emailSender);
    }

    @Test
    void validCallbackCreatesGoogleMemberRotatesSessionAndSupportsAccountAndLogout() throws Exception {
        MvcResult start = start();
        MockHttpSession session = session(start);
        String originalSessionId = session.getId();
        complete(start).andExpect(redirectedUrl("/account")).andExpect(authenticated());
        assertThat(session.getId()).isNotEqualTo(originalSessionId);
        assertThat(memberCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM social_account", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT password FROM member", String.class)).isNull();
        mvc.perform(get("/account").session(session))
                .andExpect(status().isOk())
                .andExpect(model().attribute("profileEmail", "google-fixture@gmail.com"))
                .andExpect(model().attribute("profileNickname", "Google테스트"));
        mvc.perform(post("/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(redirectedUrl("/login?logout")).andExpect(unauthenticated());
        assertThat(session.isInvalid()).isTrue();
        complete(start()).andExpect(redirectedUrl("/account")).andExpect(authenticated());
        assertThat(memberCount()).isEqualTo(1);
        verifyNoInteractions(emailSender);
    }

    @Test
    void invalidSignedTokenPropertiesAreRejectedBeforeMemberProvisioning() throws Exception {
        for (String mode : List.of("wrong_nonce", "wrong_issuer", "wrong_audience", "bad_signature", "expired")) {
            tokenEndpoint.mode = mode;
            complete(start()).andExpect(redirectedUrl("/login?social_error=failed")).andExpect(unauthenticated());
            assertThat(memberCount()).as(mode).isZero();
        }
        verifyNoInteractions(oidcUserService, emailSender);
    }

    @Test
    void existingEmailCannotBeTakenOverByGoogleLogin() throws Exception {
        jdbc.update("INSERT INTO member(email, password, nickname) VALUES(?, ?, ?)",
                "google-fixture@gmail.com", "unrelated-existing-fixture", "기존회원");
        complete(start()).andExpect(redirectedUrl("/login?social_error=account_exists")).andExpect(unauthenticated());
        assertThat(memberCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM social_account", Long.class)).isZero();
    }

    @Test
    void nonAuthoritativeEmailSignsInWithoutClaimingTheAddress() throws Exception {
        tokenEndpoint.mode = "third_party";
        MvcResult start = start();
        complete(start).andExpect(redirectedUrl("/account")).andExpect(authenticated());
        assertThat(jdbc.queryForObject("SELECT email FROM member", String.class)).isNull();
        mvc.perform(get("/account").session(session(start)))
                .andExpect(status().isOk()).andExpect(model().attribute("profileNickname", "Google테스트"));
    }

    private MvcResult start() throws Exception {
        return mvc.perform(get("/oauth2/authorization/google")).andExpect(status().is3xxRedirection()).andReturn();
    }

    private org.springframework.test.web.servlet.ResultActions complete(MvcResult result) throws Exception {
        return mvc.perform(get("/login/oauth2/code/google").session(session(result))
                .param("code", "fixture-code").param("state", query(result, "state")));
    }

    private MockHttpSession session(MvcResult result) {
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String query(MvcResult result, String name) {
        return URLDecoder.decode(UriComponentsBuilder.fromUriString(result.getResponse().getRedirectedUrl())
                .build().getQueryParams().getFirst(name), StandardCharsets.UTF_8);
    }

    private long memberCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member", Long.class);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class LocalGoogle {
        @Bean TokenEndpoint tokenEndpoint() throws Exception { return new TokenEndpoint(); }

        @Bean
        JwtDecoderFactory<ClientRegistration> localIdTokenDecoderFactory(TokenEndpoint endpoint) {
            return registration -> {
                NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) endpoint.key.getPublic()).build();
                decoder.setClaimSetConverter(OidcIdTokenDecoderFactory.createDefaultClaimTypeConverter());
                decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(ISSUER), new OidcIdTokenValidator(registration)));
                return decoder;
            };
        }
    }

    static class TokenEndpoint {
        final KeyPair key;
        final KeyPair unrelatedKey;
        final AtomicInteger calls = new AtomicInteger();
        String mode = "valid";

        TokenEndpoint() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            key = generator.generateKeyPair();
            unrelatedKey = generator.generateKeyPair();
        }

        OAuth2AccessTokenResponse response(OAuth2AuthorizationCodeGrantRequest request) {
            calls.incrementAndGet();
            Instant now = Instant.now();
            String nonce = request.getAuthorizationExchange().getAuthorizationRequest().getAdditionalParameters()
                    .get("nonce").toString();
            var claims = new JWTClaimsSet.Builder()
                    .issuer(mode.equals("wrong_issuer") ? "https://invalid.example" : ISSUER)
                    .subject("google-protocol-subject")
                    .audience(mode.equals("wrong_audience") ? "wrong-client" : request.getClientRegistration().getClientId())
                    .issueTime(Date.from(now.minusSeconds(120)))
                    .expirationTime(Date.from(mode.equals("expired") ? now.minusSeconds(90) : now.plusSeconds(300)))
                    .claim("nonce", mode.equals("wrong_nonce") ? "not-the-issued-nonce" : nonce)
                    .claim("email", mode.equals("third_party") ? "external@example.com" : "google-fixture@gmail.com")
                    .claim("email_verified", true).claim("name", "Google테스트").build();
            try {
                SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
                jwt.sign(new RSASSASigner((RSAPrivateKey) (mode.equals("bad_signature") ? unrelatedKey : key).getPrivate()));
                return OAuth2AccessTokenResponse.withToken("local-test-access-token")
                        .tokenType(OAuth2AccessToken.TokenType.BEARER).expiresIn(300)
                        .scopes(request.getClientRegistration().getScopes())
                        .additionalParameters(Map.of("id_token", jwt.serialize())).build();
            } catch (JOSEException exception) {
                throw new AssertionError("Local test signature failed", exception);
            }
        }
    }
}
