package com.businessos.operating;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped Spring Data JPA repository for {@link OperatingScheduleException} entities.
 */
public interface OperatingScheduleExceptionRepository
        extends JpaRepository<OperatingScheduleException, UUID> {

    Optional<OperatingScheduleException> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<OperatingScheduleException> findByTenantIdAndExceptionDate(
            UUID tenantId, LocalDate exceptionDate);

    List<OperatingScheduleException> findAllByTenantIdOrderByExceptionDateAsc(UUID tenantId);

    List<OperatingScheduleException> findAllByTenantIdAndExceptionDateBetweenOrderByExceptionDateAsc(
            UUID tenantId, LocalDate startDate, LocalDate endDate);
}
