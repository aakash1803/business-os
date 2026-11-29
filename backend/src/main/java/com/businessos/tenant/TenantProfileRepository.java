package com.businessos.tenant;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link TenantProfile} persistence scoped by {@code tenantId}.
 */
public interface TenantProfileRepository extends JpaRepository<TenantProfile, UUID> {

    Optional<TenantProfile> findByTenantId(UUID tenantId);
}
