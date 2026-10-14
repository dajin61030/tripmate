package com.tripmate.member;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleSocialAccountServiceTest {

    private static ValidatorFactory validatorFactory;

    @Mock
    private MemberMapper memberMapper;

    @Mock
    private SocialAccountMapper socialAccountMapper;

    private GoogleSocialAccountService service;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @BeforeEach
    void createService() {
        service = new GoogleSocialAccountService(memberMapper, socialAccountMapper, validatorFactory.getValidator());
    }

    @Test
    void registersANewVerifiedGmailMemberWithoutAPassword() {
        stubSuccessfulInsert();
        Map<String, Object> claims = validClaims();
        claims.put("email", "  USER@GMAIL.COM  ");

        Member member = service.findOrRegister(token(claims));

        assertThat(member.getMemberId()).isEqualTo(42L);
        assertThat(member.getEmail()).isEqualTo("user@gmail.com");
        assertThat(member.getPassword()).isNull();
        assertThat(member.getNickname()).isEqualTo("Google 여행자");
        verify(memberMapper).findByEmail("user@gmail.com");
        verify(socialAccountMapper).insert(42L, "google", "subject-123");
    }

    @Test
    void acceptsTheUrlIssuerProducedByTheRealSpringOidcClaimConverter() {
        stubSuccessfulInsert();
        Map<String, Object> converted = OidcIdTokenDecoderFactory.createDefaultClaimTypeConverter()
                .convert(validClaims());

        assertThat(converted.get("iss")).isInstanceOf(java.net.URL.class);
        assertThat(service.findOrRegister(token(converted)).getMemberId()).isEqualTo(42L);
    }

    @Test
    void storesAnEmailForVerifiedGoogleWorkspaceAccounts() {
        stubSuccessfulInsert();
        Map<String, Object> claims = validClaims();
        claims.put("email", "user@company.example");
        claims.put("hd", "company.example");

        assertThat(service.findOrRegister(token(claims)).getEmail()).isEqualTo("user@company.example");
    }

    @Test
    void doesNotClaimOwnershipOfAThirdPartyGoogleEmail() {
        stubSuccessfulInsert();
        Map<String, Object> claims = validClaims();
        claims.put("email", "user@example.com");

        assertThat(service.findOrRegister(token(claims)).getEmail()).isNull();
        verify(memberMapper, never()).findByEmail(anyString());
    }

    @Test
    void logsInAnExistingSubjectWithoutChangingOrRelyingOnItsEmailClaims() {
        Member member = new Member();
        member.setMemberId(9L);
        member.setEmail("old@gmail.com");
        SocialAccount account = linkedAccount("subject-123", member);
        when(socialAccountMapper.findMemberByIdentity("google", "subject-123")).thenReturn(account);
        Map<String, Object> claims = validClaims();
        claims.put("email", "changed@example.com");
        claims.put("email_verified", false);

        assertThat(service.findOrRegister(token(claims))).isSameAs(member);
        assertThat(member.getEmail()).isEqualTo("old@gmail.com");
        verifyNoInteractions(memberMapper);
    }

    @Test
    void rejectsACaseInsensitiveDatabaseMatchForADifferentSubject() {
        when(socialAccountMapper.findMemberByIdentity("google", "subject-123"))
                .thenReturn(linkedAccount("SUBJECT-123", new Member()));

        assertFailure(token(validClaims()), "social_invalid_identity");
        verifyNoInteractions(memberMapper);
    }

    @Test
    void neverAutomaticallyLinksAnExistingAccountWithTheSameEmail() {
        when(memberMapper.findByEmail("user@gmail.com")).thenReturn(new Member());

        assertFailure(token(validClaims()), "social_email_conflict");
        verify(memberMapper, never()).insert(any());
        verify(socialAccountMapper, never()).insert(any(), anyString(), anyString());
    }

    @Test
    void throwsAnAuthenticationFailureWhenAConcurrentSubjectInsertWins() {
        when(memberMapper.insert(any())).thenAnswer(invocation -> {
            Member member = invocation.getArgument(0);
            member.setMemberId(42L);
            return 1;
        });
        when(socialAccountMapper.insert(42L, "google", "subject-123"))
                .thenThrow(new DuplicateKeyException("duplicate subject"));

        assertFailure(token(validClaims()), "social_registration_conflict");
    }

    @Test
    void throwsTheSameAuthenticationFailureForAConcurrentEmailInsert() {
        when(memberMapper.insert(any())).thenThrow(new DuplicateKeyException("duplicate email"));

        assertFailure(token(validClaims()), "social_registration_conflict");
        verify(socialAccountMapper, never()).insert(any(), anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"email_verified", "email"})
    void rejectsMissingEmailVerificationClaimsForNewAccounts(String missingClaim) {
        Map<String, Object> claims = validClaims();
        claims.remove(missingClaim);

        assertFailure(token(claims), "social_email_unverified");
        verifyNoInteractions(memberMapper);
    }

    @Test
    void rejectsFalseOrWronglyTypedVerificationAndInvalidEmail() {
        Map<String, Object> claims = validClaims();
        claims.put("email_verified", false);
        assertFailure(token(claims), "social_email_unverified");
        claims.put("email_verified", "true");
        assertFailure(token(claims), "social_email_unverified");
        claims.put("email_verified", true);
        claims.put("email", "not-an-email");
        assertFailure(token(claims), "social_email_unverified");
        verifyNoInteractions(memberMapper);
    }

    @Test
    void rejectsMalformedIssuerOrSubjectBeforeLookingUpAnyAccount() {
        Map<String, Object> claims = validClaims();
        claims.put("iss", "https://accounts.google.com.attacker.example");
        assertFailure(token(claims), "social_invalid_identity");
        claims.put("iss", "https://accounts.google.com");
        claims.put("sub", "x".repeat(101));
        assertFailure(token(claims), "social_invalid_identity");
        claims.put("sub", 123L);
        assertFailure(token(claims), "social_invalid_identity");
        claims.put("sub", "  ");
        assertFailure(token(claims), "social_invalid_identity");
        verifyNoInteractions(memberMapper, socialAccountMapper);
    }

    @Test
    void truncatesNicknamesAtTwentyWholeUnicodeCodePoints() {
        stubSuccessfulInsert();
        Map<String, Object> claims = validClaims();
        claims.put("name", "  " + "\uD83D\uDE00".repeat(21) + "  ");

        assertThat(service.findOrRegister(token(claims)).getNickname())
                .isEqualTo("\uD83D\uDE00".repeat(20));
    }

    @Test
    void usesADefaultNicknameWhenTheNameClaimIsMissing() {
        stubSuccessfulInsert();
        Map<String, Object> claims = validClaims();
        claims.remove("name");

        assertThat(service.findOrRegister(token(claims)).getNickname()).isEqualTo("여행자");
    }

    private void stubSuccessfulInsert() {
        when(memberMapper.insert(any())).thenAnswer(invocation -> {
            Member member = invocation.getArgument(0);
            member.setMemberId(42L);
            return 1;
        });
        when(socialAccountMapper.insert(42L, "google", "subject-123")).thenReturn(1);
    }

    private void assertFailure(OidcIdToken token, String errorCode) {
        assertThatThrownBy(() -> service.findOrRegister(token))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        exception -> assertThat(exception.getError().getErrorCode()).isEqualTo(errorCode));
    }

    private static SocialAccount linkedAccount(String subject, Member member) {
        SocialAccount account = new SocialAccount();
        account.setProvider("google");
        account.setProviderUserId(subject);
        account.setMember(member);
        return account;
    }

    private static Map<String, Object> validClaims() {
        return new HashMap<>(Map.of("iss", "https://accounts.google.com", "sub", "subject-123",
                "email", "user@gmail.com", "email_verified", true, "name", "Google 여행자"));
    }

    private static OidcIdToken token(Map<String, Object> claims) {
        Instant issuedAt = Instant.parse("2026-10-14T00:00:00Z");
        return new OidcIdToken("synthetic-id-token", issuedAt, issuedAt.plusSeconds(300), claims);
    }
}
