package com.businessos.operating;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link OperatingExceptionShift} entities.
 */
public interface OperatingExceptionShiftRepository
        extends JpaRepository<OperatingExceptionShift, UUID> {

    List<OperatingExceptionShift> findAllByTenantIdAndExceptionIdOrderByShiftIndexAsc(
            UUID tenantId, UUID exceptionId);

    List<OperatingExceptionShift> findAllByTenantIdAndExceptionIdInOrderByExceptionIdAscShiftIndexAsc(
            UUID tenantId, Collection<UUID> exceptionIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM OperatingExceptionShift s
            WHERE s.tenantId = :tenantId
              AND s.exceptionId = :exceptionId
            """)
    void deleteAllByTenantIdAndExceptionId(
            @Param("tenantId") UUID tenantId, @Param("exceptionId") UUID exceptionId);
}
