package com.businessos.operating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.operating.OperatingConfigurationService.DayScheduleInput;
import com.businessos.operating.OperatingConfigurationService.ExceptionInput;
import com.businessos.operating.OperatingConfigurationService.ShiftInput;
import com.businessos.tenant.TenantConfigurationRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantService;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class OperatingConfigurationServiceUnitTests {

    @Test
    void weeklyValidationRejectsMissingDuplicateInvalidHolidayAndOverlappingShifts() {
        // Missing days
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(List.of(
                new DayScheduleInput(
                        DayOfWeek.MONDAY,
                        true,
                        List.of(new ShiftInput(null, LocalTime.of(9, 0), LocalTime.of(17, 0)))))))
                .isInstanceOf(BadRequestException.class);

        // Duplicate day (7 items but repeated MONDAY)
        List<DayScheduleInput> duplicateMonday = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            duplicateMonday.add(new DayScheduleInput(DayOfWeek.MONDAY, false, List.of()));
        }
        duplicateMonday.add(new DayScheduleInput(DayOfWeek.SUNDAY, false, List.of()));
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(duplicateMonday))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duplicate");

        // Non-working day containing shifts
        List<DayScheduleInput> nonWorkingWithShift = fullWeekWith(
                DayOfWeek.SUNDAY,
                false,
                List.of(new ShiftInput("Invalid", LocalTime.of(9, 0), LocalTime.of(12, 0))));
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(nonWorkingWithShift))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Non-working");

        // Working day without shifts
        List<DayScheduleInput> workingWithoutShifts = fullWeekWith(
                DayOfWeek.MONDAY, true, List.of());
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(workingWithoutShifts))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("at least one shift");

        // Too many shifts (> 10)
        List<ShiftInput> elevenShifts = new ArrayList<>();
        for (int h = 0; h < 11; h++) {
            elevenShifts.add(new ShiftInput(null, LocalTime.of(h, 0), LocalTime.of(h, 30)));
        }
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(
                fullWeekWith(DayOfWeek.MONDAY, true, elevenShifts)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("10");

        // openTime >= closeTime
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(
                fullWeekWith(
                        DayOfWeek.MONDAY,
                        true,
                        List.of(new ShiftInput(null, LocalTime.of(18, 0), LocalTime.of(9, 0))))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("strictly before");

        // Overlapping shifts
        assertThatThrownBy(() -> OperatingConfigurationService.validateWeeklyDays(
                fullWeekWith(
                        DayOfWeek.MONDAY,
                        true,
                        List.of(
                                new ShiftInput("Morning", LocalTime.of(9, 0), LocalTime.of(14, 0)),
                                new ShiftInput("Overlap", LocalTime.of(13, 30), LocalTime.of(17, 0))))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("overlap");
    }

    @Test
    void weeklyValidationAllowsAndSortsConsecutiveBackToBackShifts() {
        List<DayScheduleInput> week = fullWeekWith(
                DayOfWeek.TUESDAY,
                true,
                List.of(
                        new ShiftInput("  Afternoon  ", LocalTime.of(13, 0), LocalTime.of(17, 0)),
                        new ShiftInput("Morning", LocalTime.of(9, 0), LocalTime.of(13, 0))));

        var validated = OperatingConfigurationService.validateWeeklyDays(week);
        var tuesday = validated.get(DayOfWeek.TUESDAY);
        assertThat(tuesday.workingDay()).isTrue();
        assertThat(tuesday.shifts()).hasSize(2);
        assertThat(tuesday.shifts().get(0).label()).isEqualTo("Morning");
        assertThat(tuesday.shifts().get(1).label()).isEqualTo("Afternoon");
        assertThat(tuesday.shifts().get(0).closeTime())
                .isEqualTo(tuesday.shifts().get(1).openTime());
    }

    @Test
    void exceptionValidationEnforcesClosedModifiedRulesAndOverlapChecks() {
        LocalDate date = LocalDate.of(2026, 12, 25);

        assertThatThrownBy(() -> OperatingConfigurationService.validateExceptionInput(
                new ExceptionInput(
                        date,
                        OperatingExceptionType.CLOSED,
                        "Holiday",
                        List.of(new ShiftInput(null, LocalTime.of(9, 0), LocalTime.of(12, 0))))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("CLOSED");

        assertThatThrownBy(() -> OperatingConfigurationService.validateExceptionInput(
                new ExceptionInput(date, OperatingExceptionType.MODIFIED_HOURS, "Special", List.of())))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MODIFIED_HOURS");

        assertThatThrownBy(() -> OperatingConfigurationService.validateExceptionInput(
                new ExceptionInput(
                        date,
                        OperatingExceptionType.MODIFIED_HOURS,
                        "Bad overlap",
                        List.of(
                                new ShiftInput(null, LocalTime.of(10, 0), LocalTime.of(12, 0)),
                                new ShiftInput(null, LocalTime.of(11, 0), LocalTime.of(15, 0))))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("overlap");
    }

    @Test
    void createExceptionTranslatesConcurrentConstraintViolationToConflictException() {
        TenantService tenantService = mock(TenantService.class);
        TenantRepository tenantRepository = mock(TenantRepository.class);
        TenantConfigurationRepository tenantConfigRepo = mock(TenantConfigurationRepository.class);
        OperatingDayScheduleRepository dayScheduleRepo = mock(OperatingDayScheduleRepository.class);
        OperatingShiftRepository shiftRepo = mock(OperatingShiftRepository.class);
        OperatingScheduleExceptionRepository exceptionRepo =
                mock(OperatingScheduleExceptionRepository.class);
        OperatingExceptionShiftRepository exceptionShiftRepo =
                mock(OperatingExceptionShiftRepository.class);

        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 12, 25);
        when(exceptionRepo.findByTenantIdAndExceptionDate(tenantId, date))
                .thenReturn(Optional.empty());
        when(exceptionRepo.saveAndFlush(any(OperatingScheduleException.class)))
                .thenThrow(new DataIntegrityViolationException("uk_operating_exception_tenant_date"));

        OperatingConfigurationService service = new OperatingConfigurationService(
                tenantService,
                tenantRepository,
                tenantConfigRepo,
                dayScheduleRepo,
                shiftRepo,
                exceptionRepo,
                exceptionShiftRepo);

        assertThatThrownBy(() -> service.createException(
                userId,
                tenantId,
                new ExceptionInput(date, OperatingExceptionType.CLOSED, "Holiday", List.of())))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("2026-12-25");
    }

    private static List<DayScheduleInput> fullWeekWith(
            DayOfWeek targetDay, boolean workingDay, List<ShiftInput> shifts) {
        return Arrays.stream(DayOfWeek.values())
                .map(day -> day == targetDay
                        ? new DayScheduleInput(day, workingDay, shifts)
                        : new DayScheduleInput(day, false, List.of()))
                .toList();
    }
}
