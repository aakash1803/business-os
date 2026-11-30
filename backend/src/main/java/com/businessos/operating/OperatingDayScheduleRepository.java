package com.businessos.operating;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped Spring Data JPA repository for {@link OperatingDaySchedule} entities.
 */
public interface OperatingDayScheduleRepository extends JpaRepository<OperatingDaySchedule, UUID> {

    List<OperatingDaySchedule> findAllByTenantId(UUID tenantId);

    Optional<OperatingDaySchedule> findByTenantIdAndDayOfWeek(UUID tenantId, DayOfWeek dayOfWeek);
}
