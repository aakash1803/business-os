package com.businessos.operating;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link OperatingShift} entities.
 */
public interface OperatingShiftRepository extends JpaRepository<OperatingShift, UUID> {

    List<OperatingShift> findAllByTenantIdAndDayScheduleIdOrderByShiftIndexAsc(
            UUID tenantId, UUID dayScheduleId);

    List<OperatingShift> findAllByTenantIdOrderByDayScheduleIdAscShiftIndexAsc(UUID tenantId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM OperatingShift s WHERE s.tenantId = :tenantId")
    void deleteAllByTenantId(@Param("tenantId") UUID tenantId);
}
