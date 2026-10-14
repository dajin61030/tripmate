package com.tripmate.member;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.util.Map;

@Service
public class SocialOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final OAuth2SocialAccountService accountService;
    private final OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate;

    @Autowired
    public SocialOAuth2UserService(OAuth2SocialAccountService accountService) {
        this(accountService, new DefaultOAuth2UserService());
    }

    public SocialOAuth2UserService(OAuth2SocialAccountService accountService,
                                   OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate) {
        this.accountService = accountService;
        this.delegate = delegate;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        String provider = request.getClientRegistration().getRegistrationId();
        if (!("kakao".equals(provider) || "naver".equals(provider))
                || !AuthorizationGrantType.AUTHORIZATION_CODE.equals(
                        request.getClientRegistration().getAuthorizationGrantType())) {
            throw OAuth2SocialAccountService.invalidIdentity();
        }

        OAuth2User providerUser;
        try {
            providerUser = delegate.loadUser(request);
        } catch (IllegalArgumentException | ClassCastException exception) {
            // Some malformed success responses fail while DefaultOAuth2User builds its name attribute.
            throw OAuth2SocialAccountService.invalidIdentity();
        }
        if (providerUser == null || providerUser.getAttributes() == null) {
            throw OAuth2SocialAccountService.invalidIdentity();
        }
        Map<String, Object> attributes = providerUser.getAttributes();
        String providerUserId;
        String nickname;
        if ("kakao".equals(provider)) {
            providerUserId = kakaoId(attributes.get("id"));
            Map<?, ?> account = optionalObject(attributes.get("kakao_account"));
            Map<?, ?> profile = optionalObject(account.get("profile"));
            nickname = optionalText(profile.get("nickname"));
            if (nickname == null || nickname.isBlank()) {
                nickname = optionalText(optionalObject(attributes.get("properties")).get("nickname"));
            }
        } else {
            if (!"00".equals(attributes.get("resultcode")) || !(attributes.get("response") instanceof Map<?, ?> response)
                    || !(response.get("id") instanceof String identity)) {
                throw OAuth2SocialAccountService.invalidIdentity();
            }
            providerUserId = identity;
            nickname = optionalText(response.get("nickname"));
        }
        OAuth2SocialAccountService.validateIdentity(provider, providerUserId);
        try {
            Member member = accountService.findOrRegister(provider, providerUserId, nickname);
            return new SocialOAuth2User(member, provider, providerUserId);
        } catch (DataAccessException exception) {
            throw new OAuth2AuthenticationException(new OAuth2Error("social_login_unavailable"),
                    "소셜 로그인을 완료하지 못했습니다. 잠시 후 다시 시도해 주세요.", exception);
        }
    }

    private static String kakaoId(Object value) {
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof BigInteger)) {
            throw OAuth2SocialAccountService.invalidIdentity();
        }
        String identity = value.toString();
        OAuth2SocialAccountService.validateIdentity("kakao", identity);
        return identity;
    }

    private static Map<?, ?> optionalObject(Object value) {
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> object)) {
            throw OAuth2SocialAccountService.invalidIdentity();
        }
        return object;
    }

    private static String optionalText(Object value) {
        if (value != null && !(value instanceof String)) {
            throw OAuth2SocialAccountService.invalidIdentity();
        }
        return (String) value;
    }
}
