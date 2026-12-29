package com.businessos.attendance;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.tenant.TenantConfiguration;
import com.businessos.tenant.TenantConfigurationRepository;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Check-in and check-out for employees, and the owner's view of them. */
@Service
@Profile("!test")
public class AttendanceService {

    /** An open check-in this recent can still be checked out, so night shifts can cross midnight. */
    private static final Duration LONGEST_SHIFT = Duration.ofHours(18);

    /** Used while a business still has the untouched UTC default: businesses here are in India. */
    private static final String LOCAL_TIMEZONE = "Asia/Kolkata";

    private final TenantService tenantService;
    private final TenantMembershipRepository membershipRepository;
    private final TenantConfigurationRepository configurationRepository;
    private final AttendanceRepository attendanceRepository;

    public AttendanceService(
            TenantService tenantService,
            TenantMembershipRepository membershipRepository,
            TenantConfigurationRepository configurationRepository,
            AttendanceRepository attendanceRepository) {
        this.tenantService = tenantService;
        this.membershipRepository = membershipRepository;
        this.configurationRepository = configurationRepository;
        this.attendanceRepository = attendanceRepository;
    }

    @Transactional(readOnly = true)
    public MyAttendanceResponse getMine(UUID userId, UUID tenantId) {
        TenantMembership member = requireEmployee(userId, tenantId);
        ZoneId zone = zoneOf(tenantId);
        return toResponse(current(member, zone, Instant.now()).orElse(null), zone);
    }

    /** Only ever the caller's own records. */
    @Transactional(readOnly = true)
    public AttendanceHistoryResponse getMyHistory(UUID userId, UUID tenantId, YearMonth requested) {
        TenantMembership member = requireEmployee(userId, tenantId);
        ZoneId zone = zoneOf(tenantId);
        YearMonth currentMonth = YearMonth.now(zone);
        YearMonth month = requested != null ? requested : currentMonth;

        Map<LocalDate, List<DailyAttendanceResponse.Session>> byDate = attendanceRepository
                .findAllByMembershipIdAndWorkDateBetweenOrderByCheckInAt(
                        member.getId(), month.atDay(1), month.atEndOfMonth())
                .stream()
                .collect(Collectors.groupingBy(
                        Attendance::getWorkDate,
                        () -> new TreeMap<>(Comparator.reverseOrder()),
                        Collectors.mapping(
                                record -> new DailyAttendanceResponse.Session(
                                        record.getCheckInAt(), record.getCheckOutAt()),
                                Collectors.toList())));
        List<AttendanceHistoryResponse.Day> days = byDate.entrySet().stream()
                .map(day -> new AttendanceHistoryResponse.Day(day.getKey(), day.getValue()))
                .toList();
        return new AttendanceHistoryResponse(
                month.toString(), currentMonth.toString(), zone.getId(), days);
    }

    @Transactional
    public MyAttendanceResponse checkIn(UUID userId, UUID tenantId) {
        TenantMembership member = requireEmployee(userId, tenantId);
        ZoneId zone = zoneOf(tenantId);
        Instant now = Instant.now();
        if (current(member, zone, now).filter(record -> record.getCheckOutAt() == null).isPresent()) {
            throw new ConflictException("You have already checked in");
        }
        try {
            Attendance saved = attendanceRepository.saveAndFlush(
                    new Attendance(tenantId, member.getId(), LocalDate.ofInstant(now, zone), now));
            return toResponse(saved, zone);
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("You have already checked in");
        }
    }

    @Transactional
    public MyAttendanceResponse checkOut(UUID userId, UUID tenantId) {
        TenantMembership member = requireEmployee(userId, tenantId);
        ZoneId zone = zoneOf(tenantId);
        Instant now = Instant.now();
        Attendance attendance = current(member, zone, now)
                .filter(record -> record.getCheckOutAt() == null)
                .orElseThrow(() -> new ConflictException("Check in before checking out"));
        attendance.checkOut(now);
        return toResponse(attendance, zone);
    }

    @Transactional(readOnly = true)
    public DailyAttendanceResponse getDay(UUID userId, UUID tenantId, LocalDate requested) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, EnumSet.of(TenantRole.OWNER));
        ZoneId zone = zoneOf(tenantId);
        LocalDate today = LocalDate.now(zone);
        LocalDate date = requested != null ? requested : today;
        if (date.isAfter(today)) {
            throw new BadRequestException("Attendance is not available for future dates");
        }

        Map<UUID, List<DailyAttendanceResponse.Session>> sessions = attendanceRepository
                .findAllByTenantIdAndWorkDateOrderByCheckInAt(tenantId, date)
                .stream()
                .collect(Collectors.groupingBy(
                        Attendance::getMembershipId,
                        Collectors.mapping(
                                record -> new DailyAttendanceResponse.Session(
                                        record.getCheckInAt(), record.getCheckOutAt()),
                                Collectors.toList())));
        List<DailyAttendanceResponse.Entry> entries = membershipRepository
                .findAllWithUserByTenantId(tenantId)
                .stream()
                .filter(member -> member.getRole() != TenantRole.OWNER)
                // Anyone who attended, plus current employees who had joined by that day.
                .filter(member -> sessions.containsKey(member.getId())
                        || (member.getStatus() == TenantMembershipStatus.ACTIVE
                                && !LocalDate.ofInstant(member.getCreatedAt(), zone).isAfter(date)))
                .map(member -> {
                    String name = member.getFirstName() != null
                            ? member.getFirstName() + " " + member.getLastName()
                            : member.getUser().getName();
                    return new DailyAttendanceResponse.Entry(
                            member.getId(),
                            name != null ? name : member.getUser().getEmail(),
                            member.getUser().getEmail(),
                            sessions.getOrDefault(member.getId(), List.of()));
                })
                .toList();
        return new DailyAttendanceResponse(date, today, zone.getId(), entries);
    }

    private TenantMembership requireEmployee(UUID userId, UUID tenantId) {
        if (tenantService.requireActiveMembership(userId, tenantId) == TenantRole.OWNER) {
            throw new AccessDeniedException("Owners do not record attendance");
        }
        return membershipRepository.findByTenantIdAndUserId(tenantId, userId).orElseThrow();
    }

    /** Today's latest session, or a recent one that is still open. */
    private Optional<Attendance> current(TenantMembership member, ZoneId zone, Instant now) {
        return attendanceRepository.findFirstByMembershipIdOrderByCheckInAtDesc(member.getId())
                .filter(latest -> latest.getWorkDate().equals(LocalDate.ofInstant(now, zone))
                        || (latest.getCheckOutAt() == null
                                && latest.getCheckInAt().isAfter(now.minus(LONGEST_SHIFT))));
    }

    private ZoneId zoneOf(UUID tenantId) {
        String timezone = configurationRepository.findByTenantId(tenantId)
                .map(TenantConfiguration::getTimezone)
                .filter(value -> !TenantService.DEFAULT_TIMEZONE.equals(value))
                .orElse(LOCAL_TIMEZONE);
        return ZoneId.of(timezone);
    }

    private static MyAttendanceResponse toResponse(Attendance record, ZoneId zone) {
        return new MyAttendanceResponse(
                record != null ? record.getCheckInAt() : null,
                record != null ? record.getCheckOutAt() : null,
                zone.getId());
    }
}
