package com.tripmate.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OAuth2SocialAccountServiceTest {

    @Mock MemberMapper memberMapper;
    @Mock SocialAccountMapper socialAccountMapper;
    private OAuth2SocialAccountService service;

    @BeforeEach
    void createService() {
        service = new OAuth2SocialAccountService(memberMapper, socialAccountMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver"})
    void registersWithoutEmailPasswordOrAnyEmailLookup(String provider) {
        stubMemberInsert();
        when(socialAccountMapper.insert(42L, provider, "123")).thenReturn(1);

        Member result = service.findOrRegister(provider, "123", "  여행 친구  ");

        assertThat(result.getMemberId()).isEqualTo(42L);
        assertThat(result.getEmail()).isNull();
        assertThat(result.getPassword()).isNull();
        assertThat(result.getNickname()).isEqualTo("여행 친구");
        verify(memberMapper, never()).findByEmail(anyString());
    }

    @Test
    void reusesAnExactIdentityWithoutChangingItsProfile() {
        Member member = new Member();
        member.setMemberId(7L);
        member.setNickname("기존 이름");
        when(socialAccountMapper.findMemberByIdentity("naver", "Ab+/="))
                .thenReturn(linked("naver", "Ab+/=", member));

        assertThat(service.findOrRegister("naver", "Ab+/=", "새 이름")).isSameAs(member);
        assertThat(member.getNickname()).isEqualTo("기존 이름");
        verifyNoInteractions(memberMapper);
    }

    @Test
    void rejectsCaseInsensitiveOrWrongProviderDatabaseMatches() {
        when(socialAccountMapper.findMemberByIdentity("naver", "AbC"))
                .thenReturn(linked("naver", "abc", new Member()));
        assertFailure("naver", "AbC", "social_invalid_identity");
        when(socialAccountMapper.findMemberByIdentity("kakao", "123"))
                .thenReturn(linked("naver", "123", new Member()));
        assertFailure("kakao", "123", "social_invalid_identity");
        verifyNoInteractions(memberMapper);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "google", "KAKAO", "unknown"})
    void refusesUnknownProvidersBeforeDatabaseAccess(String provider) {
        assertFailure(provider, "123", "social_invalid_identity");
        verifyNoInteractions(memberMapper, socialAccountMapper);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", " AbC", "AbC ", "Ab C", "Ab\nC", "Ab\u0000C", "Ab\u00a0C"})
    void refusesMissingWhitespaceOrControlCharactersInTheIdentity(String identity) {
        assertFailure("naver", identity, "social_invalid_identity");
        verifyNoInteractions(memberMapper, socialAccountMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "+1", "01", "1.0", "9223372036854775808", "abc"})
    void requiresKakaoIdentityToBeACanonicalPositiveLong(String identity) {
        assertFailure("kakao", identity, "social_invalid_identity");
        verifyNoInteractions(memberMapper, socialAccountMapper);
    }

    @Test
    void rejectsIdentifiersLongerThanTheSchemaWithoutTruncatingThem() {
        assertFailure("naver", "a".repeat(101), "social_invalid_identity");
        verifyNoInteractions(memberMapper, socialAccountMapper);
    }

    @Test
    void throwsOutOfTheTransactionWhenTheSocialInsertConflicts() {
        stubMemberInsert();
        when(socialAccountMapper.insert(42L, "naver", "id"))
                .thenThrow(new DuplicateKeyException("internal constraint details"));

        assertFailure("naver", "id", "social_registration_conflict");
    }

    @Test
    void alsoRejectsAnUnexpectedZeroRowLinkInsert() {
        stubMemberInsert();

        assertFailure("naver", "id", "social_registration_conflict");
    }

    @Test
    void truncatesAtWholeUnicodeCodePointsAndDefaultsMissingNames() {
        stubMemberInsert();
        when(socialAccountMapper.insert(42L, "naver", "id")).thenReturn(1);

        assertThat(service.findOrRegister("naver", "id", "\uD83D\uDE00".repeat(21)).getNickname())
                .isEqualTo("\uD83D\uDE00".repeat(20));
        assertThat(service.findOrRegister("naver", "id", null).getNickname()).isEqualTo("여행자");
    }

    private void stubMemberInsert() {
        when(memberMapper.insert(any())).thenAnswer(invocation -> {
            Member member = invocation.getArgument(0);
            member.setMemberId(42L);
            return 1;
        });
    }

    private void assertFailure(String provider, String id, String code) {
        assertThatThrownBy(() -> service.findOrRegister(provider, id, "이름"))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        failure -> assertThat(failure.getError().getErrorCode()).isEqualTo(code));
    }

    private static SocialAccount linked(String provider, String id, Member member) {
        SocialAccount account = new SocialAccount();
        account.setProvider(provider);
        account.setProviderUserId(id);
        account.setMember(member);
        return account;
    }
}
