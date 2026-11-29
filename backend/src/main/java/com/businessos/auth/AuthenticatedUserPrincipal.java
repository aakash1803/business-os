package com.businessos.auth;

import java.util.UUID;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;

/**
 * Contract for authenticated Spring Security principals that carry a local application user UUID.
 */
public interface AuthenticatedUserPrincipal {

    UUID getUserId();

    static UUID requireUserId(AuthenticatedUserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new AuthenticationCredentialsNotFoundException(
                    "Authenticated local user principal is required");
        }
        return principal.getUserId();
    }
}
