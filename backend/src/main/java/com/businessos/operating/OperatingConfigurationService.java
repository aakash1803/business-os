package com.businessos.operating;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantConfiguration;
import com.businessos.tenant.TenantConfigurationRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tenant-scoped business operating schedule, exception, and effective schedule resolution service.
 */
@Service
@Profile("!test")
public class OperatingConfigurationService {

    public static final int MAX_SHIFTS_PER_DAY = 10;
    private static final int MAX_SHIFT_LABEL_LENGTH = 64;
    private static final int MAX_EXCEPTION_REASON_LENGTH = 255;

    private static final Set<TenantRole> OWNER_ONLY =
            EnumSet.of(TenantRole.OWNER);

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantConfigurationRepository tenantConfigurationRepository;
    private final OperatingDayScheduleRepository dayScheduleRepository;
    private final OperatingShiftRepository shiftRepository;
    private final OperatingScheduleExceptionRepository exceptionRepository;
    private final OperatingExceptionShiftRepository exceptionShiftRepository;

    public OperatingConfigurationService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantConfigurationRepository tenantConfigurationRepository,
            OperatingDayScheduleRepository dayScheduleRepository,
            OperatingShiftRepository shiftRepository,
            OperatingScheduleExceptionRepository exceptionRepository,
            OperatingExceptionShiftRepository exceptionShiftRepository) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.tenantConfigurationRepository = tenantConfigurationRepository;
        this.dayScheduleRepository = dayScheduleRepository;
        this.shiftRepository = shiftRepository;
        this.exceptionRepository = exceptionRepository;
        this.exceptionShiftRepository = exceptionShiftRepository;
    }

    @Transactional(readOnly = true)
    public WeeklyScheduleResult getWeeklySchedule(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        String timezone = resolveTenantTimezone(tenantId);

        List<OperatingDaySchedule> schedules = dayScheduleRepository.findAllByTenantId(tenantId);
        if (schedules.isEmpty()) {
            List<DayScheduleResult> emptyWeek = java.util.Arrays.stream(DayOfWeek.values())
                    .map(day -> new DayScheduleResult(day, false, List.of()))
                    .toList();
            return new WeeklyScheduleResult(tenantId, timezone, false, emptyWeek);
        }

        Map<DayOfWeek, OperatingDaySchedule> byDay = new EnumMap<>(DayOfWeek.class);
        for (OperatingDaySchedule schedule : schedules) {
            byDay.put(schedule.getDayOfWeek(), schedule);
        }

        List<OperatingShift> allShifts =
                shiftRepository.findAllByTenantIdOrderByDayScheduleIdAscShiftIndexAsc(tenantId);
        Map<UUID, List<ShiftResult>> shiftsByDayId = new HashMap<>();
        for (OperatingShift shift : allShifts) {
            shiftsByDayId
                    .computeIfAbsent(shift.getDayScheduleId(), ignored -> new ArrayList<>())
                    .add(toShiftResult(shift));
        }

        List<DayScheduleResult> days = new ArrayList<>(7);
        for (DayOfWeek day : DayOfWeek.values()) {
            OperatingDaySchedule schedule = byDay.get(day);
            if (schedule == null) {
                days.add(new DayScheduleResult(day, false, List.of()));
            } else {
                List<ShiftResult> shifts = List.copyOf(
                        shiftsByDayId.getOrDefault(schedule.getId(), List.of()));
                days.add(new DayScheduleResult(day, schedule.isWorkingDay(), shifts));
            }
        }
        return new WeeklyScheduleResult(tenantId, timezone, true, List.copyOf(days));
    }

    @Transactional
    public WeeklyScheduleResult replaceWeeklySchedule(
            UUID userId, UUID tenantId, List<DayScheduleInput> daysInput) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        Map<DayOfWeek, ValidatedDaySchedule> validatedDays = validateWeeklyDays(daysInput);

        // Lock parent tenant row to serialize full-week delete + insert replacement across threads.
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        shiftRepository.deleteAllByTenantId(tenantId);
        dayScheduleRepository.deleteAllByTenantId(tenantId);

        List<OperatingDaySchedule> dayEntities = new ArrayList<>(7);
        for (DayOfWeek day : DayOfWeek.values()) {
            ValidatedDaySchedule validated = validatedDays.get(day);
            dayEntities.add(new OperatingDaySchedule(tenantId, day, validated.workingDay()));
        }
        List<OperatingDaySchedule> savedDays = dayScheduleRepository.saveAllAndFlush(dayEntities);

        Map<DayOfWeek, OperatingDaySchedule> savedByDay = new EnumMap<>(DayOfWeek.class);
        for (OperatingDaySchedule savedDay : savedDays) {
            savedByDay.put(savedDay.getDayOfWeek(), savedDay);
        }

        List<OperatingShift> shiftEntities = new ArrayList<>();
        List<DayScheduleResult> results = new ArrayList<>(7);
        for (DayOfWeek day : DayOfWeek.values()) {
            OperatingDaySchedule savedDay = savedByDay.get(day);
            ValidatedDaySchedule validated = validatedDays.get(day);
            List<ValidatedShift> shifts = validated.shifts();
            for (int i = 0; i < shifts.size(); i++) {
                ValidatedShift s = shifts.get(i);
                shiftEntities.add(new OperatingShift(
                        savedDay, i, s.label(), s.openTime(), s.closeTime()));
            }
        }

        List<OperatingShift> savedShifts = shiftEntities.isEmpty()
                ? List.of()
                : shiftRepository.saveAllAndFlush(shiftEntities);

        Map<UUID, List<ShiftResult>> savedShiftsByDayId = new HashMap<>();
        for (OperatingShift savedShift : savedShifts) {
            savedShiftsByDayId
                    .computeIfAbsent(savedShift.getDayScheduleId(), ignored -> new ArrayList<>())
                    .add(toShiftResult(savedShift));
        }

        for (DayOfWeek day : DayOfWeek.values()) {
            OperatingDaySchedule savedDay = savedByDay.get(day);
            List<ShiftResult> dayShiftResults = List.copyOf(
                    savedShiftsByDayId.getOrDefault(savedDay.getId(), List.of()));
            results.add(new DayScheduleResult(day, savedDay.isWorkingDay(), dayShiftResults));
        }

        return new WeeklyScheduleResult(
                tenantId, resolveTenantTimezone(tenantId), true, List.copyOf(results));
    }

    @Transactional(readOnly = true)
    public List<ExceptionResult> listExceptions(
            UUID userId, UUID tenantId, LocalDate fromDate, LocalDate toDate) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BadRequestException("From date must not be after to date");
        }

        List<OperatingScheduleException> exceptions;
        if (fromDate != null && toDate != null) {
            exceptions = exceptionRepository
                    .findAllByTenantIdAndExceptionDateBetweenOrderByExceptionDateAsc(
                            tenantId, fromDate, toDate);
        } else {
            exceptions = exceptionRepository
                    .findAllByTenantIdOrderByExceptionDateAsc(tenantId)
                    .stream()
                    .filter(ex -> fromDate == null || !ex.getExceptionDate().isBefore(fromDate))
                    .filter(ex -> toDate == null || !ex.getExceptionDate().isAfter(toDate))
                    .toList();
        }

        if (exceptions.isEmpty()) {
            return List.of();
        }

        List<UUID> exceptionIds = exceptions.stream()
                .map(OperatingScheduleException::getId)
                .toList();
        List<OperatingExceptionShift> allShifts = exceptionShiftRepository
                .findAllByTenantIdAndExceptionIdInOrderByExceptionIdAscShiftIndexAsc(
                        tenantId, exceptionIds);
        Map<UUID, List<ShiftResult>> shiftsByExceptionId = new HashMap<>();
        for (OperatingExceptionShift shift : allShifts) {
            shiftsByExceptionId
                    .computeIfAbsent(shift.getExceptionId(), ignored -> new ArrayList<>())
                    .add(toShiftResult(shift));
        }

        return exceptions.stream()
                .map(exception -> toExceptionResult(
                        exception,
                        List.copyOf(shiftsByExceptionId.getOrDefault(exception.getId(), List.of()))))
                .toList();
    }

    @Transactional(readOnly = true)
    public ExceptionResult getException(UUID userId, UUID tenantId, UUID exceptionId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        OperatingScheduleException exception = requireExceptionInTenant(tenantId, exceptionId);
        List<ShiftResult> shifts = exceptionShiftRepository
                .findAllByTenantIdAndExceptionIdOrderByShiftIndexAsc(tenantId, exceptionId)
                .stream()
                .map(OperatingConfigurationService::toShiftResult)
                .toList();
        return toExceptionResult(exception, shifts);
    }

    @Transactional
    public ExceptionResult createException(UUID userId, UUID tenantId, ExceptionInput input) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        ValidatedException validated = validateExceptionInput(input);

        if (exceptionRepository
                .findByTenantIdAndExceptionDate(tenantId, validated.exceptionDate())
                .isPresent()) {
            throw new ConflictException(
                    "An operating schedule exception already exists for " + validated.exceptionDate());
        }

        OperatingScheduleException saved;
        try {
            saved = exceptionRepository.saveAndFlush(new OperatingScheduleException(
                    tenantId,
                    validated.exceptionDate(),
                    validated.exceptionType(),
                    validated.reason()));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "An operating schedule exception already exists for " + validated.exceptionDate(),
                    ex);
        }

        List<ShiftResult> savedShifts = persistExceptionShifts(saved, validated.shifts());
        return toExceptionResult(saved, savedShifts);
    }

    @Transactional
    public ExceptionResult updateException(
            UUID userId, UUID tenantId, UUID exceptionId, ExceptionInput input) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        ValidatedException validated = validateExceptionInput(input);

        OperatingScheduleException exception = requireExceptionInTenant(tenantId, exceptionId);
        exceptionRepository.findByTenantIdAndExceptionDate(tenantId, validated.exceptionDate())
                .filter(existing -> !existing.getId().equals(exceptionId))
                .ifPresent(existing -> {
                    throw new ConflictException(
                            "An operating schedule exception already exists for "
                                    + validated.exceptionDate());
                });

        exception.setExceptionDate(validated.exceptionDate());
        exception.setExceptionType(validated.exceptionType());
        exception.setReason(validated.reason());

        OperatingScheduleException saved;
        try {
            saved = exceptionRepository.saveAndFlush(exception);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "An operating schedule exception already exists for " + validated.exceptionDate(),
                    ex);
        }

        exceptionShiftRepository.deleteAllByTenantIdAndExceptionId(tenantId, exceptionId);
        List<ShiftResult> savedShifts = persistExceptionShifts(saved, validated.shifts());
        return toExceptionResult(saved, savedShifts);
    }

    @Transactional
    public void deleteException(UUID userId, UUID tenantId, UUID exceptionId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        OperatingScheduleException exception = requireExceptionInTenant(tenantId, exceptionId);

        exceptionShiftRepository.deleteAllByTenantIdAndExceptionId(tenantId, exceptionId);
        exceptionRepository.delete(exception);
        exceptionRepository.flush();
    }

    @Transactional(readOnly = true)
    public EffectiveScheduleResult resolveEffectiveSchedule(
            UUID userId, UUID tenantId, LocalDate date) {
        if (date == null) {
            throw new BadRequestException("Date is required");
        }
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        String timezone = resolveTenantTimezone(tenantId);
        DayOfWeek dayOfWeek = date.getDayOfWeek();

        var exceptionOpt = exceptionRepository.findByTenantIdAndExceptionDate(tenantId, date);
        if (exceptionOpt.isPresent()) {
            OperatingScheduleException exception = exceptionOpt.get();
            if (exception.getExceptionType() == OperatingExceptionType.CLOSED) {
                return new EffectiveScheduleResult(
                        tenantId,
                        date,
                        dayOfWeek,
                        timezone,
                        false,
                        EffectiveResolutionSource.EXCEPTION_CLOSED,
                        exception.getReason(),
                        List.of());
            }
            List<ShiftResult> shifts = exceptionShiftRepository
                    .findAllByTenantIdAndExceptionIdOrderByShiftIndexAsc(
                            tenantId, exception.getId())
                    .stream()
                    .map(OperatingConfigurationService::toShiftResult)
                    .toList();
            return new EffectiveScheduleResult(
                    tenantId,
                    date,
                    dayOfWeek,
                    timezone,
                    true,
                    EffectiveResolutionSource.EXCEPTION_MODIFIED,
                    exception.getReason(),
                    shifts);
        }

        var weeklyOpt = dayScheduleRepository.findByTenantIdAndDayOfWeek(tenantId, dayOfWeek);
        if (weeklyOpt.isEmpty()) {
            return new EffectiveScheduleResult(
                    tenantId,
                    date,
                    dayOfWeek,
                    timezone,
                    false,
                    EffectiveResolutionSource.UNCONFIGURED,
                    null,
                    List.of());
        }

        OperatingDaySchedule weekly = weeklyOpt.get();
        if (!weekly.isWorkingDay()) {
            return new EffectiveScheduleResult(
                    tenantId,
                    date,
                    dayOfWeek,
                    timezone,
                    false,
                    EffectiveResolutionSource.WEEKLY_HOLIDAY,
                    null,
                    List.of());
        }

        List<ShiftResult> weeklyShifts = shiftRepository
                .findAllByTenantIdAndDayScheduleIdOrderByShiftIndexAsc(tenantId, weekly.getId())
                .stream()
                .map(OperatingConfigurationService::toShiftResult)
                .toList();
        return new EffectiveScheduleResult(
                tenantId,
                date,
                dayOfWeek,
                timezone,
                true,
                EffectiveResolutionSource.WEEKLY_SCHEDULE,
                null,
                weeklyShifts);
    }

    private OperatingScheduleException requireExceptionInTenant(UUID tenantId, UUID exceptionId) {
        if (exceptionId == null) {
            throw new BadRequestException("Exception ID is required");
        }
        return exceptionRepository.findByIdAndTenantId(exceptionId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Operating schedule exception not found"));
    }

    private List<ShiftResult> persistExceptionShifts(
            OperatingScheduleException exception, List<ValidatedShift> shifts) {
        if (shifts.isEmpty()) {
            return List.of();
        }
        List<OperatingExceptionShift> entities = new ArrayList<>(shifts.size());
        for (int i = 0; i < shifts.size(); i++) {
            ValidatedShift s = shifts.get(i);
            entities.add(new OperatingExceptionShift(
                    exception, i, s.label(), s.openTime(), s.closeTime()));
        }
        return exceptionShiftRepository.saveAllAndFlush(entities)
                .stream()
                .map(OperatingConfigurationService::toShiftResult)
                .toList();
    }

    private String resolveTenantTimezone(UUID tenantId) {
        return tenantConfigurationRepository.findByTenantId(tenantId)
                .map(TenantConfiguration::getTimezone)
                .orElse(TenantService.DEFAULT_TIMEZONE);
    }

    static Map<DayOfWeek, ValidatedDaySchedule> validateWeeklyDays(List<DayScheduleInput> daysInput) {
        if (daysInput == null || daysInput.size() != DayOfWeek.values().length) {
            throw new BadRequestException(
                    "All seven days of the week (MONDAY through SUNDAY) must be provided exactly once");
        }

        Map<DayOfWeek, ValidatedDaySchedule> byDay = new EnumMap<>(DayOfWeek.class);
        for (DayScheduleInput input : daysInput) {
            if (input == null || input.dayOfWeek() == null) {
                throw new BadRequestException("Each weekly day entry must include dayOfWeek");
            }
            if (byDay.containsKey(input.dayOfWeek())) {
                throw new BadRequestException("Duplicate dayOfWeek entry: " + input.dayOfWeek());
            }

            List<ValidatedShift> shifts = validateShifts(
                    input.shifts(),
                    input.workingDay(),
                    "Non-working day " + input.dayOfWeek() + " must not contain shifts",
                    "Working day " + input.dayOfWeek() + " must contain at least one shift",
                    input.dayOfWeek().name());
            byDay.put(input.dayOfWeek(), new ValidatedDaySchedule(input.workingDay(), shifts));
        }

        if (byDay.size() != DayOfWeek.values().length) {
            throw new BadRequestException(
                    "All seven days of the week (MONDAY through SUNDAY) must be provided exactly once");
        }
        return byDay;
    }

    static ValidatedException validateExceptionInput(ExceptionInput input) {
        if (input == null) {
            throw new BadRequestException("Exception payload is required");
        }
        if (input.exceptionDate() == null) {
            throw new BadRequestException("Exception date is required");
        }
        if (input.exceptionType() == null) {
            throw new BadRequestException("Exception type is required");
        }
        String reason = normalizeOptional(
                input.reason(), "Reason", MAX_EXCEPTION_REASON_LENGTH);
        boolean expectsShifts = input.exceptionType() == OperatingExceptionType.MODIFIED_HOURS;
        List<ValidatedShift> shifts = validateShifts(
                input.shifts(),
                expectsShifts,
                "CLOSED exception must not contain shifts",
                "MODIFIED_HOURS exception must contain at least one shift",
                input.exceptionDate().toString());
        return new ValidatedException(
                input.exceptionDate(), input.exceptionType(), reason, shifts);
    }

    private static List<ValidatedShift> validateShifts(
            List<ShiftInput> rawShifts,
            boolean expectsShifts,
            String emptyExpectedMessage,
            String nonEmptyExpectedMessage,
            String contextLabel) {
        List<ShiftInput> entries = rawShifts == null ? List.of() : rawShifts;
        if (!expectsShifts) {
            if (!entries.isEmpty()) {
                throw new BadRequestException(emptyExpectedMessage);
            }
            return List.of();
        }
        if (entries.isEmpty()) {
            throw new BadRequestException(nonEmptyExpectedMessage);
        }
        if (entries.size() > MAX_SHIFTS_PER_DAY) {
            throw new BadRequestException(
                    "Cannot configure more than " + MAX_SHIFTS_PER_DAY + " shifts for " + contextLabel);
        }

        List<ValidatedShift> normalized = new ArrayList<>(entries.size());
        for (ShiftInput entry : entries) {
            if (entry == null) {
                throw new BadRequestException("Shift entry must not be null");
            }
            if (entry.openTime() == null || entry.closeTime() == null) {
                throw new BadRequestException("Shift openTime and closeTime are required");
            }
            if (!entry.openTime().isBefore(entry.closeTime())) {
                throw new BadRequestException(
                        "Shift openTime must be strictly before closeTime on " + contextLabel);
            }
            String label = normalizeOptional(
                    entry.label(), "Shift label", MAX_SHIFT_LABEL_LENGTH);
            normalized.add(new ValidatedShift(label, entry.openTime(), entry.closeTime()));
        }

        normalized.sort(Comparator.comparing(ValidatedShift::openTime)
                .thenComparing(ValidatedShift::closeTime));

        for (int i = 1; i < normalized.size(); i++) {
            ValidatedShift prev = normalized.get(i - 1);
            ValidatedShift curr = normalized.get(i);
            // Consecutive back-to-back shifts (curr.openTime == prev.closeTime) are allowed.
            if (curr.openTime().isBefore(prev.closeTime())) {
                throw new BadRequestException(
                        "Shifts must not overlap on " + contextLabel);
            }
        }
        return List.copyOf(normalized);
    }

    private static String normalizeOptional(String value, String fieldLabel, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(
                    fieldLabel + " must not exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    private static ShiftResult toShiftResult(OperatingShift shift) {
        return new ShiftResult(
                shift.getId(),
                shift.getShiftIndex(),
                shift.getLabel(),
                shift.getOpenTime(),
                shift.getCloseTime());
    }

    private static ShiftResult toShiftResult(OperatingExceptionShift shift) {
        return new ShiftResult(
                shift.getId(),
                shift.getShiftIndex(),
                shift.getLabel(),
                shift.getOpenTime(),
                shift.getCloseTime());
    }

    private static ExceptionResult toExceptionResult(
            OperatingScheduleException exception, List<ShiftResult> shifts) {
        return new ExceptionResult(
                exception.getId(),
                exception.getTenantId(),
                exception.getExceptionDate(),
                exception.getExceptionType(),
                exception.getReason(),
                List.copyOf(shifts),
                exception.getCreatedAt(),
                exception.getUpdatedAt());
    }

    public record ShiftInput(String label, LocalTime openTime, LocalTime closeTime) {}

    public record DayScheduleInput(
            DayOfWeek dayOfWeek, boolean workingDay, List<ShiftInput> shifts) {}

    public record ExceptionInput(
            LocalDate exceptionDate,
            OperatingExceptionType exceptionType,
            String reason,
            List<ShiftInput> shifts) {}

    public record ShiftResult(
            UUID id, int shiftIndex, String label, LocalTime openTime, LocalTime closeTime) {}

    public record DayScheduleResult(
            DayOfWeek dayOfWeek, boolean workingDay, List<ShiftResult> shifts) {}

    public record WeeklyScheduleResult(
            UUID tenantId, String timezone, boolean configured, List<DayScheduleResult> days) {}

    public record ExceptionResult(
            UUID id,
            UUID tenantId,
            LocalDate exceptionDate,
            OperatingExceptionType exceptionType,
            String reason,
            List<ShiftResult> shifts,
            java.time.Instant createdAt,
            java.time.Instant updatedAt) {}

    public enum EffectiveResolutionSource {
        EXCEPTION_CLOSED,
        EXCEPTION_MODIFIED,
        WEEKLY_SCHEDULE,
        WEEKLY_HOLIDAY,
        UNCONFIGURED
    }

    public record EffectiveScheduleResult(
            UUID tenantId,
            LocalDate date,
            DayOfWeek dayOfWeek,
            String timezone,
            boolean open,
            EffectiveResolutionSource source,
            String reason,
            List<ShiftResult> shifts) {}

    record ValidatedShift(String label, LocalTime openTime, LocalTime closeTime) {}

    record ValidatedDaySchedule(boolean workingDay, List<ValidatedShift> shifts) {}

    record ValidatedException(
            LocalDate exceptionDate,
            OperatingExceptionType exceptionType,
            String reason,
            List<ValidatedShift> shifts) {}
}
