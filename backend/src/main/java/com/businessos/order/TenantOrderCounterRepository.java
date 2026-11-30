package com.businessos.order;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for {@link TenantOrderCounter} allocation and locking.
 */
public interface TenantOrderCounterRepository extends JpaRepository<TenantOrderCounter, UUID> {

    Optional<TenantOrderCounter> findByTenantId(UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM TenantOrderCounter c WHERE c.tenantId = :tenantId")
    Optional<TenantOrderCounter> findByTenantIdForUpdate(@Param("tenantId") UUID tenantId);
}
