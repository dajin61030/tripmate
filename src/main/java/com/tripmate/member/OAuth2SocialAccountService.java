package com.tripmate.member;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OAuth2SocialAccountService {

    private final MemberMapper memberMapper;
    private final SocialAccountMapper socialAccountMapper;

    public OAuth2SocialAccountService(MemberMapper memberMapper, SocialAccountMapper socialAccountMapper) {
        this.memberMapper = memberMapper;
        this.socialAccountMapper = socialAccountMapper;
    }

    // Call only after the OAuth2 client has obtained this identity from the provider's user-info endpoint.
    @Transactional
    public Member findOrRegister(String provider, String providerUserId, String nickname) {
        validateIdentity(provider, providerUserId);
        SocialAccount existing = socialAccountMapper.findMemberByIdentity(provider, providerUserId);
        if (existing != null) {
            // SQL collation must never broaden the provider's case-sensitive identity comparison.
            if (!provider.equals(existing.getProvider()) || !providerUserId.equals(existing.getProviderUserId())
                    || existing.getMember() == null) {
                throw invalidIdentity();
            }
            return existing.getMember();
        }

        Member member = new Member();
        member.setEmail(null);
        member.setPassword(null);
        member.setNickname(normalizeNickname(nickname));
        try {
            if (memberMapper.insert(member) != 1 || member.getMemberId() == null
                    || socialAccountMapper.insert(member.getMemberId(), provider, providerUserId) != 1) {
                throw registrationFailure(null);
            }
        } catch (DuplicateKeyException exception) {
            // Escaping the transaction also rolls back the member insert before a link collision.
            throw registrationFailure(exception);
        }
        return member;
    }

    static void validateIdentity(String provider, String providerUserId) {
        if (!("kakao".equals(provider) || "naver".equals(provider)) || providerUserId == null
                || providerUserId.isBlank() || providerUserId.codePointCount(0, providerUserId.length()) > 100
                || providerUserId.codePoints().anyMatch(value -> Character.isWhitespace(value)
                        || Character.isSpaceChar(value) || Character.isISOControl(value))) {
            throw invalidIdentity();
        }
        if ("kakao".equals(provider)) {
            try {
                if (!providerUserId.matches("[1-9][0-9]{0,18}") || Long.parseLong(providerUserId) <= 0) {
                    throw invalidIdentity();
                }
            } catch (NumberFormatException exception) {
                throw invalidIdentity();
            }
        }
    }

    private static String normalizeNickname(String nickname) {
        String value = nickname == null ? "" : nickname.strip();
        if (value.isBlank()) {
            return "여행자";
        }
        return value.codePointCount(0, value.length()) <= 20
                ? value : value.substring(0, value.offsetByCodePoints(0, 20));
    }

    static OAuth2AuthenticationException invalidIdentity() {
        return new OAuth2AuthenticationException(new OAuth2Error("social_invalid_identity"),
                "소셜 계정 정보를 확인할 수 없습니다.");
    }

    private static OAuth2AuthenticationException registrationFailure(Throwable cause) {
        return new OAuth2AuthenticationException(new OAuth2Error("social_registration_conflict"),
                "소셜 계정 등록을 완료하지 못했습니다. 다시 로그인해 주세요.", cause);
    }
}
