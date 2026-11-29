package com.businessos.auth;

import com.businessos.user.AppUser;
import com.businessos.user.AppUserProvisioningService;
import com.businessos.user.AppUserStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Resolves or provisions the local {@link AppUser} on Cognito OIDC login and exposes
 * {@link CognitoOidcUser} implementing {@link AuthenticatedUserPrincipal}.
 */
@Service
@Profile("!test")
public class CognitoOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final AppUserProvisioningService appUserProvisioningService;
    private final OAuth2UserService<OidcUserRequest, OidcUser> delegate;

    @Autowired
    public CognitoOidcUserService(AppUserProvisioningService appUserProvisioningService) {
        this(appUserProvisioningService, new OidcUserService());
    }

    public CognitoOidcUserService(
            AppUserProvisioningService appUserProvisioningService,
            OAuth2UserService<OidcUserRequest, OidcUser> delegate) {
        this.appUserProvisioningService = appUserProvisioningService;
        this.delegate = delegate;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcUser oidcUser = delegate.loadUser(userRequest);

        String cognitoSub = oidcUser.getSubject();
        if (!StringUtils.hasText(cognitoSub)) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    "invalid_user_info_response",
                    "Missing required Cognito subject claim",
                    null));
        }

        String email = oidcUser.getEmail();
        if (!StringUtils.hasText(email)) {
            throw new OAuth2AuthenticationException(new OAuth2Error(
                    "invalid_user_info_response",
                    "Missing required email claim",
                    null));
        }

        AppUser appUser = appUserProvisioningService.findOrProvisionUser(
                cognitoSub,
                email,
                oidcUser.getFullName());

        if (appUser.getStatus() != AppUserStatus.ACTIVE) {
            throw new InactiveUserException(appUser.getId());
        }

        return new CognitoOidcUser(appUser.getId(), oidcUser);
    }
}
