package com.businessos.config;

import com.businessos.auth.AuthenticatedUserPrincipal;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.AuditorAware;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Resolves the local application user UUID from SecurityContextHolder for JPA auditing,
 * falling back to {@link #SYSTEM_ACTOR_ID} for unauthenticated background operations.
 *
 * <p>{@link #SYSTEM_ACTOR_ID} is a sentinel audit actor UUID and does not require a
 * corresponding {@code app_user} row or fake Cognito subject in the database. Future
 * schema migrations must therefore store {@code created_by} and {@code updated_by} as
 * audit actor UUIDs without a strict foreign key constraint to {@code app_user(id)}.
 */
@Component("auditorProvider")
public class SecurityAuditorAware implements AuditorAware<UUID> {

    /**
     * Deterministic sentinel actor UUID used for unauthenticated system operations
     * (e.g., scheduled jobs and webhooks). Intentionally has no corresponding row in
     * {@code app_user}; audit columns do not hold foreign keys to {@code app_user(id)}.
     */
    public static final UUID SYSTEM_ACTOR_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    private static final Logger log = LoggerFactory.getLogger(SecurityAuditorAware.class);

    @Override
    public Optional<UUID> getCurrentAuditor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.of(SYSTEM_ACTOR_ID);
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthenticatedUserPrincipal localUser) {
            UUID userId = localUser.getUserId();
            if (userId != null) {
                return Optional.of(userId);
            }
        }

        log.debug(
                "Authenticated principal of type {} has no local application user UUID; using system actor",
                principal != null ? principal.getClass().getName() : "null");
        return Optional.of(SYSTEM_ACTOR_ID);
    }
}
