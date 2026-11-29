package com.businessos.tenant;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link TenantConfiguration} persistence scoped by {@code tenantId}.
 */
public interface TenantConfigurationRepository extends JpaRepository<TenantConfiguration, UUID> {

    Optional<TenantConfiguration> findByTenantId(UUID tenantId);
}
