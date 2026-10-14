package com.tripmate.member;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.io.Serial;
import java.util.Map;

public class GoogleOidcUser extends MemberPrincipal implements OidcUser, SocialMemberPrincipal {

    @Serial
    private static final long serialVersionUID = 1L;

    private final OidcIdToken idToken;
    private final OidcUserInfo userInfo;
    private final String subject;

    public GoogleOidcUser(Member member, OidcUser oidcUser) {
        super(member);
        idToken = oidcUser.getIdToken();
        userInfo = oidcUser.getUserInfo();
        subject = idToken.getSubject();
        eraseCredentials();
    }

    @Override
    public String getEmailAddress() {
        return super.getUsername();
    }

    @Override
    public String getProvider() {
        return "google";
    }

    @Override
    public String getUsername() {
        String email = getEmailAddress();
        return email == null ? "google:" + subject : email;
    }

    @Override
    public String getName() {
        return subject;
    }

    @JsonIgnore
    @Override
    public Map<String, Object> getClaims() {
        return idToken.getClaims();
    }

    @JsonIgnore
    @Override
    public Map<String, Object> getAttributes() {
        return getClaims();
    }

    @JsonIgnore
    @Override
    public OidcUserInfo getUserInfo() {
        return userInfo;
    }

    @JsonIgnore
    @Override
    public OidcIdToken getIdToken() {
        return idToken;
    }
}
