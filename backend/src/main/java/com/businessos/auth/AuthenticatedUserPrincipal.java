package com.businessos.auth;

import java.util.UUID;

/**
 * Contract for authenticated Spring Security principals that carry a local application user UUID.
 */
public interface AuthenticatedUserPrincipal {

    UUID getUserId();
}
