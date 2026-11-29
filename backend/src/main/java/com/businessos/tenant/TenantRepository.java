package com.businessos.tenant;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link Tenant} persistence.
 */
public interface TenantRepository extends JpaRepository<Tenant, UUID> {
}
