package com.tripmate.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocialOAuth2UserServiceTest {

    @Mock OAuth2SocialAccountService accountService;
    @Mock OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate;
    private SocialOAuth2UserService service;

    @BeforeEach
    void createService() {
        service = new SocialOAuth2UserService(accountService, delegate);
    }

    @Test
    void preservesLargeIntegralKakaoIdsAndPrefersTheCurrentProfileNickname() {
        OAuth2UserRequest request = request("kakao");
        when(delegate.loadUser(request)).thenReturn(user(Map.of("id", 9007199254740993L,
                "kakao_account", Map.of("email", "ignored@example.com", "profile", Map.of("nickname", "현재 닉네임")),
                "properties", Map.of("nickname", "옛 닉네임"))));
        when(accountService.findOrRegister("kakao", "9007199254740993", "현재 닉네임")).thenReturn(member());

        SocialOAuth2User principal = (SocialOAuth2User) service.loadUser(request);

        assertThat(principal.getName()).isEqualTo("kakao:9007199254740993");
        assertThat(principal.getUsername()).isEqualTo(principal.getName());
        assertThat(principal.getEmailAddress()).isNull();
        assertThat(principal.getProvider()).isEqualTo("kakao");
        assertThat(principal.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER");
        assertThat(principal.getAttributes()).containsOnlyKeys("provider", "id");
    }

    @Test
    void fallsBackToTheLegacyKakaoNicknameOnlyWhenTheCurrentOneIsMissing() {
        OAuth2UserRequest request = request("kakao");
        when(delegate.loadUser(request)).thenReturn(user(Map.of("id", 123,
                "properties", Map.of("nickname", "이전 닉네임"))));
        when(accountService.findOrRegister("kakao", "123", "이전 닉네임")).thenReturn(member());

        service.loadUser(request);

        verify(accountService).findOrRegister("kakao", "123", "이전 닉네임");
    }

    @Test
    void acceptsMissingOptionalKakaoProfileInformation() {
        OAuth2UserRequest request = request("kakao");
        when(delegate.loadUser(request)).thenReturn(user(Map.of("id", BigInteger.valueOf(123))));
        when(accountService.findOrRegister("kakao", "123", null)).thenReturn(member());

        assertThat(service.loadUser(request).getName()).isEqualTo("kakao:123");
    }

    @ParameterizedTest
    @MethodSource("invalidKakaoIds")
    void rejectsNonIntegralNegativeMissingAndOverflowingKakaoIds(Object identity) {
        OAuth2UserRequest request = request("kakao");
        Map<String, Object> attributes = new HashMap<>();
        if (identity != null) {
            attributes.put("id", identity);
        }
        when(delegate.loadUser(request)).thenReturn(user(attributes));

        assertFailure(request, "social_invalid_identity");
        verifyNoInteractions(accountService);
    }

    @Test
    void usesTheExactNestedNaverIdentityAndNeverCarriesItsEmailOrTokenIntoThePrincipal() throws Exception {
        OAuth2UserRequest request = request("naver");
        when(delegate.loadUser(request)).thenReturn(user(Map.of("resultcode", "00", "response",
                Map.of("id", "Ab+/=Case", "nickname", "네이버 닉네임", "email", "private@example.com",
                        "access_token", "private-response-token"))));
        when(accountService.findOrRegister("naver", "Ab+/=Case", "네이버 닉네임")).thenReturn(member());

        SocialOAuth2User principal = (SocialOAuth2User) service.loadUser(request);
        String json = JsonMapper.builder().build().writeValueAsString(principal);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(principal);
        }

        assertThat(principal.getName()).isEqualTo("naver:Ab+/=Case");
        assertThat(principal.getPassword()).isNull();
        assertThat(json).doesNotContain("private@example.com", "private-response-token", "password-hash", "attributes");
        assertThat(bytes.toString(StandardCharsets.ISO_8859_1))
                .doesNotContain("private@example.com", "private-response-token", "password-hash");
    }

    @ParameterizedTest
    @MethodSource("invalidNaverResponses")
    void rejectsUnsuccessfulOrMalformedNaverResponses(Map<String, Object> attributes) {
        OAuth2UserRequest request = request("naver");
        when(delegate.loadUser(request)).thenReturn(user(attributes));

        assertFailure(request, "social_invalid_identity");
        verifyNoInteractions(accountService);
    }

    @Test
    void turnsMalformedDefaultDelegateResponsesIntoASanitizedAuthenticationFailure() {
        OAuth2UserRequest request = request("naver");
        when(delegate.loadUser(request)).thenThrow(new IllegalArgumentException("private raw response detail"));

        assertFailure(request, "social_invalid_identity");
        verifyNoInteractions(accountService);
    }

    @Test
    void refusesUnsupportedProvidersBeforeLoadingAnyRemoteProfile() {
        assertFailure(request("google"), "social_invalid_identity");
        verifyNoInteractions(accountService, delegate);
    }

    @Test
    void turnsDatabaseAvailabilityFailuresIntoASafeLoginError() {
        OAuth2UserRequest request = request("kakao");
        when(delegate.loadUser(request)).thenReturn(user(Map.of("id", 123)));
        when(accountService.findOrRegister("kakao", "123", null))
                .thenThrow(new DataAccessResourceFailureException("private connection detail"));

        assertFailure(request, "social_login_unavailable");
    }

    private void assertFailure(OAuth2UserRequest request, String code) {
        assertThatThrownBy(() -> service.loadUser(request))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        failure -> assertThat(failure.getError().getErrorCode()).isEqualTo(code))
                .hasMessageNotContaining("private");
    }

    private static Stream<Object> invalidKakaoIds() {
        return Stream.of(null, "123", 0, -1L, 1.0, 1.2, new BigDecimal("1"),
                new BigInteger("9223372036854775808"), true);
    }

    private static Stream<Map<String, Object>> invalidNaverResponses() {
        return Stream.of(Map.of(), Map.of("resultcode", "024"),
                Map.of("resultcode", 0, "response", Map.of("id", "abc")),
                Map.of("resultcode", "00", "response", "not-an-object"),
                Map.of("resultcode", "00", "response", Map.of("id", 123)),
                Map.of("resultcode", "00", "response", Map.of("id", " abc")),
                Map.of("resultcode", "00", "response", Map.of("id", "x".repeat(101))),
                Map.of("resultcode", "00", "response", Map.of("id", "abc", "nickname", 123)));
    }

    private static OAuth2User user(Map<String, Object> attributes) {
        Map<String, Object> values = new HashMap<>(attributes);
        values.put("test-name", "intermediate-provider-user");
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_ADMIN")), values, "test-name");
    }

    private static Member member() {
        Member member = new Member();
        member.setMemberId(42L);
        member.setNickname("회원 닉네임");
        member.setPassword("password-hash");
        return member;
    }

    private static OAuth2UserRequest request(String provider) {
        ClientRegistration registration = ClientRegistration.withRegistrationId(provider)
                .clientId("test-client").clientSecret("test-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/login/oauth2/code/" + provider)
                .authorizationUri("https://provider.invalid/authorize")
                .tokenUri("https://provider.invalid/token").userInfoUri("https://provider.invalid/me")
                .userNameAttributeName("naver".equals(provider) ? "response" : "id").build();
        Instant now = Instant.now();
        return new OAuth2UserRequest(registration, new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                "test-only-access-token", now, now.plusSeconds(300)));
    }
}
