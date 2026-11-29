package com.businessos.tenant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link TenantMembership} queries scoped by tenant and/or user.
 */
public interface TenantMembershipRepository extends JpaRepository<TenantMembership, UUID> {

    Optional<TenantMembership> findByTenantIdAndUserId(UUID tenantId, UUID userId);

    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);

    List<TenantMembership> findAllByUserId(UUID userId);

    List<TenantMembership> findAllByTenantId(UUID tenantId);
}
