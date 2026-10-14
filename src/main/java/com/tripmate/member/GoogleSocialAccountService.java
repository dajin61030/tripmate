package com.tripmate.member;

import jakarta.validation.Validator;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URL;
import java.util.Map;
import java.util.Set;

@Service
public class GoogleSocialAccountService {

    private static final String PROVIDER = "google";
    private static final Set<String> GOOGLE_ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");

    private final MemberMapper memberMapper;
    private final SocialAccountMapper socialAccountMapper;
    private final Validator validator;

    public GoogleSocialAccountService(MemberMapper memberMapper, SocialAccountMapper socialAccountMapper,
                                      Validator validator) {
        this.memberMapper = memberMapper;
        this.socialAccountMapper = socialAccountMapper;
        this.validator = validator;
    }

    // The caller must use the ID token already verified by Spring Security's OIDC authentication provider.
    @Transactional
    public Member findOrRegister(OidcIdToken verifiedIdToken) {
        String subject = validatedSubject(verifiedIdToken);
        SocialAccount existing = socialAccountMapper.findMemberByIdentity(PROVIDER, subject);
        if (existing != null) {
            // The database collation may compare identifiers without case sensitivity.
            if (!PROVIDER.equals(existing.getProvider()) || !subject.equals(existing.getProviderUserId())
                    || existing.getMember() == null) {
                throw failure("social_invalid_identity", "Google 계정 정보를 확인할 수 없습니다.");
            }
            return existing.getMember();
        }

        Map<String, Object> claims = verifiedIdToken.getClaims();
        String email = verifiedEmail(claims);
        Object hostedDomain = claims.get("hd");
        if (hostedDomain != null && (!(hostedDomain instanceof String) || ((String) hostedDomain).isBlank())) {
            throw failure("social_invalid_identity", "Google 계정 정보를 확인할 수 없습니다.");
        }
        boolean googleControlsEmail = email.endsWith("@gmail.com") || hostedDomain instanceof String;
        String storedEmail = googleControlsEmail ? email : null;
        if (storedEmail != null && memberMapper.findByEmail(storedEmail) != null) {
            throw failure("social_email_conflict", "이미 같은 이메일로 가입한 계정이 있습니다. 기존 로그인 방법을 사용해 주세요.");
        }

        Member member = new Member();
        member.setEmail(storedEmail);
        member.setPassword(null);
        member.setNickname(nickname(claims.get("name")));
        try {
            if (memberMapper.insert(member) != 1 || member.getMemberId() == null) {
                throw failure("social_registration_conflict", "Google 계정 등록을 완료하지 못했습니다. 다시 로그인해 주세요.");
            }
            if (socialAccountMapper.insert(member.getMemberId(), PROVIDER, subject) != 1) {
                throw failure("social_registration_conflict", "Google 계정 등록을 완료하지 못했습니다. 다시 로그인해 주세요.");
            }
        } catch (DuplicateKeyException exception) {
            // Throw out of this transaction: neither an orphan member nor a partial link may remain.
            throw new OAuth2AuthenticationException(new OAuth2Error("social_registration_conflict"),
                    "Google 계정 등록을 완료하지 못했습니다. 다시 로그인해 주세요.", exception);
        }
        return member;
    }

    static String validatedSubject(OidcIdToken idToken) {
        if (idToken == null) {
            throw failure("social_invalid_identity", "Google 계정 정보를 확인할 수 없습니다.");
        }
        Object issuer = idToken.getClaims().get("iss");
        String issuerValue = issuer instanceof URL url ? url.toExternalForm()
                : issuer instanceof String text ? text : null;
        Object subject = idToken.getClaims().get("sub");
        if (issuerValue == null || !GOOGLE_ISSUERS.contains(issuerValue)
                || !(subject instanceof String value) || value.isBlank()
                || value.codePointCount(0, value.length()) > 100) {
            throw failure("social_invalid_identity", "Google 계정 정보를 확인할 수 없습니다.");
        }
        return (String) subject;
    }

    private String verifiedEmail(Map<String, Object> claims) {
        if (!Boolean.TRUE.equals(claims.get("email_verified")) || !(claims.get("email") instanceof String rawEmail)) {
            throw failure("social_email_unverified", "Google 계정의 이메일 인증 상태를 확인해 주세요.");
        }
        String email = MemberService.normalizeEmail(rawEmail);
        if (!validator.validateValue(SignupRequest.class, "email", email).isEmpty()) {
            throw failure("social_email_unverified", "Google 계정의 이메일 인증 상태를 확인해 주세요.");
        }
        return email;
    }

    private static String nickname(Object name) {
        String value = name instanceof String text ? text.strip() : "";
        if (value.isBlank()) {
            return "여행자";
        }
        int characterCount = value.codePointCount(0, value.length());
        return characterCount <= 20 ? value : value.substring(0, value.offsetByCodePoints(0, 20));
    }

    private static OAuth2AuthenticationException failure(String code, String message) {
        return new OAuth2AuthenticationException(new OAuth2Error(code), message);
    }
}
