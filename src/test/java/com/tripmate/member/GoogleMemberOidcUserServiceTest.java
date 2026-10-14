package com.tripmate.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleMemberOidcUserServiceTest {

    @Mock
    private GoogleSocialAccountService accountService;

    @Mock
    private OAuth2UserService<OidcUserRequest, OidcUser> delegate;

    private GoogleMemberOidcUserService service;

    @BeforeEach
    void createService() {
        service = new GoogleMemberOidcUserService(accountService, delegate);
    }

    @Test
    void loadsTheStandardOidcUserBeforeResolvingTheLocalMember() {
        OidcIdToken token = idToken("synthetic-id-token", "subject-123");
        OidcUserRequest request = request("google", token);
        when(delegate.loadUser(request)).thenReturn(oidcUser(token, null));
        when(accountService.findOrRegister(token)).thenReturn(member(null));

        OidcUser result = service.loadUser(request);

        assertThat(result).isInstanceOf(GoogleOidcUser.class);
        GoogleOidcUser principal = (GoogleOidcUser) result;
        assertThat(principal.getMemberId()).isEqualTo(42L);
        assertThat(principal.getUsername()).isEqualTo("google:subject-123");
        assertThat(principal.getEmailAddress()).isNull();
        assertThat(principal.getName()).isEqualTo("subject-123");
        assertThat(principal.getPassword()).isNull();
        assertThat(principal.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER");
        var order = inOrder(delegate, accountService);
        order.verify(delegate).loadUser(request);
        order.verify(accountService).findOrRegister(token);
    }

    @Test
    void usesOnlyTheVerifiedIdTokenForAccountEmailAndProfileClaims() {
        OidcIdToken token = idToken("synthetic-id-token", "subject-123");
        OidcUserRequest request = request("google", token);
        OidcUserInfo userInfo = new OidcUserInfo(Map.of("sub", "subject-123",
                "email", "different@example.com", "name", "Different profile"));
        when(delegate.loadUser(request)).thenReturn(oidcUser(token, userInfo));
        when(accountService.findOrRegister(token)).thenReturn(member("user@gmail.com"));

        GoogleOidcUser principal = (GoogleOidcUser) service.loadUser(request);

        assertThat(principal.getUsername()).isEqualTo("user@gmail.com");
        assertThat(principal.getEmailAddress()).isEqualTo("user@gmail.com");
        assertThat(principal.getClaims()).containsEntry("email", "user@gmail.com");
        assertThat(principal.getAttributes()).containsEntry("name", "Google 여행자");
    }

    @Test
    void refusesAUserInfoSubjectThatDoesNotMatchTheVerifiedToken() {
        OidcIdToken token = idToken("synthetic-id-token", "subject-123");
        OidcUserRequest request = request("google", token);
        when(delegate.loadUser(request)).thenReturn(oidcUser(token,
                new OidcUserInfo(Map.of("sub", "different-subject"))));

        assertFailure(request, "social_invalid_identity");
        verifyNoInteractions(accountService);
    }

    @Test
    void refusesAReplacementIdTokenReturnedByTheDelegate() {
        OidcUserRequest request = request("google", idToken("verified-token", "subject-123"));
        when(delegate.loadUser(request)).thenReturn(oidcUser(idToken("replacement-token", "subject-123"), null));

        assertFailure(request, "social_invalid_identity");
        verifyNoInteractions(accountService);
    }

    @Test
    void refusesOtherProvidersBeforeCallingTheDelegate() {
        assertFailure(request("other", idToken("synthetic-id-token", "subject-123")), "social_invalid_identity");
        verifyNoInteractions(accountService, delegate);
    }

    @Test
    void presentsDatabaseUnavailabilityAsAnAuthenticationFailure() {
        OidcIdToken token = idToken("synthetic-id-token", "subject-123");
        OidcUserRequest request = request("google", token);
        when(delegate.loadUser(request)).thenReturn(oidcUser(token, null));
        when(accountService.findOrRegister(token))
                .thenThrow(new DataAccessResourceFailureException("internal connection details"));

        assertFailure(request, "social_login_unavailable");
    }

    @Test
    void doesNotSerializeTheIdTokenOrPasswordToJson() {
        GoogleOidcUser principal = new GoogleOidcUser(member("user@gmail.com"),
                oidcUser(idToken("synthetic-secret-token", "subject-123"), null));

        String json = JsonMapper.builder().build().writeValueAsString(principal);

        assertThat(json).doesNotContain("synthetic-secret-token", "password-hash", "\"idToken\"", "\"password\"");
    }

    private void assertFailure(OidcUserRequest request, String errorCode) {
        assertThatThrownBy(() -> service.loadUser(request))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        exception -> assertThat(exception.getError().getErrorCode()).isEqualTo(errorCode));
    }

    private static Member member(String email) {
        Member member = new Member();
        member.setMemberId(42L);
        member.setEmail(email);
        member.setPassword("password-hash");
        member.setNickname("회원 닉네임");
        return member;
    }

    private static DefaultOidcUser oidcUser(OidcIdToken token, OidcUserInfo userInfo) {
        return new DefaultOidcUser(List.of(new SimpleGrantedAuthority("OIDC_USER")), token, userInfo);
    }

    private static OidcIdToken idToken(String value, String subject) {
        Instant issuedAt = Instant.parse("2026-10-14T00:00:00Z");
        return new OidcIdToken(value, issuedAt, issuedAt.plusSeconds(300),
                Map.of("iss", "https://accounts.google.com", "sub", subject, "email", "user@gmail.com",
                        "email_verified", true, "name", "Google 여행자"));
    }

    private static OidcUserRequest request(String registrationId, OidcIdToken token) {
        ClientRegistration registration = ClientRegistration.withRegistrationId(registrationId)
                .clientId("test-client").clientSecret("test-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/login/oauth2/code/google")
                .scope("openid", "email", "profile")
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .tokenUri("https://oauth2.googleapis.com/token")
                .jwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                .issuerUri("https://accounts.google.com")
                .userInfoUri("https://openidconnect.googleapis.com/v1/userinfo")
                .userNameAttributeName("sub").clientName("Google").build();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                "synthetic-access-token", token.getIssuedAt(), token.getExpiresAt());
        return new OidcUserRequest(registration, accessToken, token);
    }
}
