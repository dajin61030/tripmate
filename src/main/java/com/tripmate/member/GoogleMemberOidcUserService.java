package com.tripmate.member;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

@Service
public class GoogleMemberOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final GoogleSocialAccountService accountService;
    private final OAuth2UserService<OidcUserRequest, OidcUser> delegate;

    @Autowired
    public GoogleMemberOidcUserService(GoogleSocialAccountService accountService) {
        this(accountService, new OidcUserService());
    }

    public GoogleMemberOidcUserService(GoogleSocialAccountService accountService,
                                       OAuth2UserService<OidcUserRequest, OidcUser> delegate) {
        this.accountService = accountService;
        this.delegate = delegate;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) throws OAuth2AuthenticationException {
        if (!"google".equals(request.getClientRegistration().getRegistrationId())) {
            throw invalidIdentity();
        }
        OidcIdToken verifiedIdToken = request.getIdToken();
        String subject = GoogleSocialAccountService.validatedSubject(verifiedIdToken);
        OidcUser oidcUser = delegate.loadUser(request);
        if (oidcUser == null || oidcUser.getIdToken() == null
                || !verifiedIdToken.getTokenValue().equals(oidcUser.getIdToken().getTokenValue())
                || !subject.equals(oidcUser.getClaims().get("sub"))
                || (oidcUser.getUserInfo() != null && !subject.equals(oidcUser.getUserInfo().getSubject()))) {
            throw invalidIdentity();
        }
        try {
            Member member = accountService.findOrRegister(verifiedIdToken);
            return new GoogleOidcUser(member, oidcUser);
        } catch (DataAccessException exception) {
            throw new OAuth2AuthenticationException(new OAuth2Error("social_login_unavailable"),
                    "Google 로그인을 완료하지 못했습니다. 잠시 후 다시 시도해 주세요.", exception);
        }
    }

    private static OAuth2AuthenticationException invalidIdentity() {
        return new OAuth2AuthenticationException(new OAuth2Error("social_invalid_identity"),
                "Google 계정 정보를 확인할 수 없습니다.");
    }
}
