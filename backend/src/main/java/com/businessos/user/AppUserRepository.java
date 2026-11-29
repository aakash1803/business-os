package com.businessos.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link AppUser} persistence and Cognito subject lookup.
 */
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    Optional<AppUser> findByCognitoSub(String cognitoSub);

    boolean existsByIdAndStatus(UUID id, AppUserStatus status);
}
