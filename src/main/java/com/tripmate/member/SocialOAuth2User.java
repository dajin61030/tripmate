package com.tripmate.member;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.io.Serial;
import java.util.Map;

public class SocialOAuth2User extends MemberPrincipal implements OAuth2User, SocialMemberPrincipal {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String provider;
    private final String providerUserId;

    public SocialOAuth2User(Member member, String provider, String providerUserId) {
        super(member);
        OAuth2SocialAccountService.validateIdentity(provider, providerUserId);
        this.provider = provider;
        this.providerUserId = providerUserId;
        eraseCredentials();
    }

    @Override
    public String getProvider() {
        return provider;
    }

    @Override
    public String getEmailAddress() {
        return super.getUsername();
    }

    @Override
    public String getUsername() {
        return getName();
    }

    @Override
    public String getName() {
        return provider + ":" + providerUserId;
    }

    @JsonIgnore
    @Override
    public Map<String, Object> getAttributes() {
        // Keep neither the provider's raw profile nor any token in the authenticated principal.
        return Map.of("provider", provider, "id", providerUserId);
    }
}
