package com.businessos.operating;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link OperatingDaySchedule} entities.
 */
public interface OperatingDayScheduleRepository extends JpaRepository<OperatingDaySchedule, UUID> {

    List<OperatingDaySchedule> findAllByTenantId(UUID tenantId);

    Optional<OperatingDaySchedule> findByTenantIdAndDayOfWeek(UUID tenantId, DayOfWeek dayOfWeek);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM OperatingDaySchedule d WHERE d.tenantId = :tenantId")
    void deleteAllByTenantId(@Param("tenantId") UUID tenantId);
}
