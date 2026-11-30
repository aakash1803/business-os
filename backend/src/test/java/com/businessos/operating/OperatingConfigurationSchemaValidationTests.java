package com.businessos.operating;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessos.tenant.BusinessType;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validates M8 operating configuration JPA mappings against PostgreSQL 16 ({@code ddl-auto=validate})
 * inside auto-rolled-back transactions so existing database rows remain untouched.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class OperatingConfigurationSchemaValidationTests {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private OperatingDayScheduleRepository dayScheduleRepository;

    @Autowired
    private OperatingShiftRepository shiftRepository;

    @Autowired
    private OperatingScheduleExceptionRepository exceptionRepository;

    @Autowired
    private OperatingExceptionShiftRepository exceptionShiftRepository;

    @Autowired
    private EntityManager entityManager;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @Transactional
    void repositoriesPersistQueryAndLoadLazyAssociationsWithinRolledBackTransaction() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Operating Schema Test Tenant", BusinessType.TIFFIN, TenantStatus.ACTIVE));
        Tenant otherTenant = tenantRepository.saveAndFlush(
                new Tenant("Other Operating Tenant", BusinessType.SALON, TenantStatus.ACTIVE));
        UUID tenantId = tenant.getId();

        // Pessimistic-write lookup works on active tenant
        assertThat(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .isPresent();

        OperatingDaySchedule monday = dayScheduleRepository.saveAndFlush(
                new OperatingDaySchedule(tenantId, DayOfWeek.MONDAY, true));
        OperatingDaySchedule sunday = dayScheduleRepository.saveAndFlush(
                new OperatingDaySchedule(tenantId, DayOfWeek.SUNDAY, false));

        assertThat(monday.getId()).isNotNull();
        assertThat(monday.getCreatedAt()).isNotNull();
        assertThat(monday.getCreatedBy()).isNotNull();

        shiftRepository.saveAndFlush(new OperatingShift(
                monday, 0, "Morning", LocalTime.of(8, 0), LocalTime.of(12, 0)));
        OperatingShift evening = shiftRepository.saveAndFlush(new OperatingShift(
                monday, 1, "Evening", LocalTime.of(17, 0), LocalTime.of(21, 0)));

        OperatingScheduleException holiday = exceptionRepository.saveAndFlush(
                new OperatingScheduleException(
                        tenantId,
                        LocalDate.of(2026, 12, 25),
                        OperatingExceptionType.CLOSED,
                        "Christmas Holiday"));
        OperatingScheduleException modified = exceptionRepository.saveAndFlush(
                new OperatingScheduleException(
                        tenantId,
                        LocalDate.of(2026, 12, 31),
                        OperatingExceptionType.MODIFIED_HOURS,
                        "New Year Eve"));
        OperatingExceptionShift specialShift = exceptionShiftRepository.saveAndFlush(
                new OperatingExceptionShift(
                        modified, 0, "Afternoon", LocalTime.of(11, 0), LocalTime.of(16, 0)));

        entityManager.flush();
        entityManager.clear();

        // Weekly queries are tenant-scoped
        assertThat(dayScheduleRepository.findAllByTenantId(tenantId))
                .hasSize(2)
                .extracting(OperatingDaySchedule::getDayOfWeek)
                .containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.SUNDAY);
        assertThat(dayScheduleRepository.findAllByTenantId(otherTenant.getId())).isEmpty();
        assertThat(dayScheduleRepository.findByTenantIdAndDayOfWeek(tenantId, DayOfWeek.MONDAY))
                .isPresent();
        assertThat(dayScheduleRepository.findByTenantIdAndDayOfWeek(otherTenant.getId(), DayOfWeek.MONDAY))
                .isEmpty();

        entityManager.clear();
        List<OperatingShift> shifts = shiftRepository
                .findAllByTenantIdAndDayScheduleIdOrderByShiftIndexAsc(tenantId, monday.getId());
        assertThat(shifts)
                .hasSize(2)
                .extracting(OperatingShift::getLabel)
                .containsExactly("Morning", "Evening");
        assertThat(Hibernate.isInitialized(shifts.get(1).getDaySchedule())).isFalse();
        assertThat(shifts.get(1).getId()).isEqualTo(evening.getId());
        assertThat(shiftRepository
                .findAllByTenantIdAndDayScheduleIdOrderByShiftIndexAsc(otherTenant.getId(), monday.getId()))
                .isEmpty();

        // Exception queries are tenant-scoped and ordered by exceptionDate
        List<OperatingScheduleException> range = exceptionRepository
                .findAllByTenantIdAndExceptionDateBetweenOrderByExceptionDateAsc(
                        tenantId,
                        LocalDate.of(2026, 12, 1),
                        LocalDate.of(2026, 12, 31));
        assertThat(range)
                .hasSize(2)
                .extracting(OperatingScheduleException::getId)
                .containsExactly(holiday.getId(), modified.getId());

        assertThat(exceptionRepository.findByIdAndTenantId(holiday.getId(), otherTenant.getId()))
                .isEmpty();
        assertThat(exceptionRepository.findByIdAndTenantId(holiday.getId(), tenantId))
                .isPresent();

        entityManager.clear();
        List<OperatingExceptionShift> exShifts = exceptionShiftRepository
                .findAllByTenantIdAndExceptionIdOrderByShiftIndexAsc(tenantId, modified.getId());
        assertThat(exShifts).hasSize(1);
        assertThat(exShifts.get(0).getId()).isEqualTo(specialShift.getId());
        assertThat(Hibernate.isInitialized(exShifts.get(0).getException())).isFalse();
        assertThat(exceptionShiftRepository
                .findAllByTenantIdAndExceptionIdOrderByShiftIndexAsc(otherTenant.getId(), modified.getId()))
                .isEmpty();
    }
}
