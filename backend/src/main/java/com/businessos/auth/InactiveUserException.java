package com.businessos.auth;

import java.util.UUID;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/**
 * Thrown during OAuth2/OIDC authentication when a matched local {@code AppUser} is not active.
 */
public class InactiveUserException extends OAuth2AuthenticationException {

    private final UUID userId;

    public InactiveUserException(UUID userId) {
        super(new OAuth2Error("user_inactive", "User account is inactive", null));
        this.userId = userId;
    }

    public UUID getUserId() {
        return userId;
    }
}
