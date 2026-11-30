package com.businessos.tenant;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link TenantCapability} settings.
 */
public interface TenantCapabilityRepository extends JpaRepository<TenantCapability, UUID> {

    List<TenantCapability> findAllByTenantIdOrderByCapabilityAsc(UUID tenantId);

    Optional<TenantCapability> findByTenantIdAndCapability(
            UUID tenantId, BusinessCapability capability);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tc FROM TenantCapability tc WHERE tc.tenantId = :tenantId AND tc.capability = :capability")
    Optional<TenantCapability> findByTenantIdAndCapabilityForUpdate(
            @Param("tenantId") UUID tenantId, @Param("capability") BusinessCapability capability);
}
