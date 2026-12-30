package com.businessos.lead;

import com.businessos.tenant.Permission;
import com.businessos.attendance.Attendance;
import com.businessos.attendance.AttendanceRepository;
import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.BusinessClock;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The owner's read-only view of who did what on a day. */
@Service
@Profile("!test")
public class LeadProgressService {

    private final TenantService tenantService;
    private final TenantMembershipRepository membershipRepository;
    private final AttendanceRepository attendanceRepository;
    private final BusinessClock clock;
    private final LeadRepository leadRepository;
    private final LeadTaskRepository taskRepository;
    private final LeadActivityRepository activityRepository;

    private final LeadPaymentRepository paymentRepository;

    public LeadProgressService(
            TenantService tenantService,
            TenantMembershipRepository membershipRepository,
            AttendanceRepository attendanceRepository,
            BusinessClock clock,
            LeadRepository leadRepository,
            LeadTaskRepository taskRepository,
            LeadActivityRepository activityRepository,
            LeadPaymentRepository paymentRepository) {
        this.tenantService = tenantService;
        this.membershipRepository = membershipRepository;
        this.attendanceRepository = attendanceRepository;
        this.clock = clock;
        this.leadRepository = leadRepository;
        this.taskRepository = taskRepository;
        this.activityRepository = activityRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public TeamProgressResponse team(UUID userId, UUID tenantId, LocalDate requested) {
        Day day = day(userId, tenantId, requested);
        Map<UUID, List<LeadTask>> tasks = taskRepository
                .findAllByTenantIdAndDueDate(tenantId, day.date())
                .stream()
                .filter(task -> task.getState() != TaskState.MOVED)
                .collect(Collectors.groupingBy(LeadTask::getMembershipId));
        // Calls are credited to whoever recorded them, not to whoever holds the lead now.
        Map<UUID, List<LeadActivity>> calls = calls(tenantId, day).stream()
                .collect(Collectors.groupingBy(LeadActivity::getCreatedBy));
        Map<UUID, List<Attendance>> attendance = attendanceRepository
                .findAllByTenantIdAndWorkDateOrderByCheckInAt(tenantId, day.date())
                .stream()
                .collect(Collectors.groupingBy(Attendance::getMembershipId));
        // A rejected sale is not a conversion.
        Set<UUID> rejected = paymentRepository
                .findAllByTenantIdAndPaidOnBetweenOrderByCreatedAt(tenantId, day.date(), day.date())
                .stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.REJECTED)
                .map(LeadPayment::getLeadId)
                .collect(Collectors.toSet());
        Map<UUID, List<LeadActivity>> payments = activities(tenantId, day, LeadActivityType.PAYMENT)
                .stream()
                .filter(activity -> !rejected.contains(activity.getLeadId()))
                .collect(Collectors.groupingBy(LeadActivity::getCreatedBy));
        boolean isToday = day.date().equals(day.today());
        Map<UUID, Long> overdue = leadRepository
                .findOverdue(tenantId, day.today())
                .stream()
                .collect(Collectors.groupingBy(Lead::getAssignedMembershipId, Collectors.counting()));

        List<TeamProgressResponse.Row> rows = membershipRepository
                .findAllWithUserByTenantId(tenantId)
                .stream()
                .filter(member -> member.getRole() != TenantRole.OWNER)
                // Current employees, and anyone else who worked that day.
                .filter(member -> member.getStatus() == TenantMembershipStatus.ACTIVE
                        || tasks.containsKey(member.getId())
                        || calls.containsKey(member.getUserId()))
                .map(member -> row(
                        member,
                        tasks.getOrDefault(member.getId(), List.of()),
                        calls.getOrDefault(member.getUserId(), List.of()),
                        payments.getOrDefault(member.getUserId(), List.of()),
                        attendance.getOrDefault(member.getId(), List.of()),
                        isToday ? overdue.getOrDefault(member.getId(), 0L).intValue() : null))
                .toList();
        return new TeamProgressResponse(day.date(), day.today(), day.zone().getId(), rows);
    }

    @Transactional(readOnly = true)
    public EmployeeProgressResponse employee(
            UUID userId, UUID tenantId, UUID membershipId, LocalDate requested) {
        Day day = day(userId, tenantId, requested);
        TenantMembership member = membershipRepository.findByIdAndTenantId(membershipId, tenantId)
                .filter(found -> found.getRole() != TenantRole.OWNER)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
        return listOf(member, day);
    }

    /** The signed-in employee's own list for a day. */
    @Transactional(readOnly = true)
    public EmployeeProgressResponse mine(UUID userId, UUID tenantId, LocalDate requested) {
        tenantService.requireActiveMembership(userId, tenantId);
        TenantMembership member = membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
        return listOf(member, dayOf(tenantId, requested));
    }

    private EmployeeProgressResponse listOf(TenantMembership member, Day day) {
        UUID tenantId = member.getTenantId();
        UUID membershipId = member.getId();
        List<LeadTask> tasks = taskRepository
                .findAllByTenantIdAndMembershipIdAndDueDate(tenantId, membershipId, day.date())
                .stream()
                .filter(task -> task.getState() != TaskState.MOVED)
                .sorted(Comparator.comparing(LeadTask::getKind)
                        .thenComparing(LeadTask::getCreatedAt)
                        .thenComparing(LeadTask::getId))
                .toList();
        Map<UUID, Lead> leads = leadRepository
                .findAllById(tasks.stream().map(LeadTask::getLeadId).toList())
                .stream()
                .collect(Collectors.toMap(Lead::getId, Function.identity()));
        // Oldest first, so the latest call on a lead is the one kept.
        Map<UUID, LeadActivity> lastCall = calls(tenantId, day).stream()
                .filter(call -> call.getCreatedBy().equals(member.getUserId()))
                .collect(Collectors.toMap(
                        LeadActivity::getLeadId, Function.identity(), (earlier, later) -> later));
        Map<UUID, String> names = membershipRepository.findAllWithUserByTenantId(tenantId).stream()
                .collect(Collectors.toMap(TenantMembership::getId, TenantMembership::getDisplayName));

        List<EmployeeProgressResponse.Item> items = tasks.stream()
                .map(task -> {
                    LeadActivity call = lastCall.get(task.getLeadId());
                    return new EmployeeProgressResponse.Item(
                            task.getKind(),
                            task.getState() == TaskState.DONE,
                            LeadService.toResponse(leads.get(task.getLeadId()), names),
                            call != null ? call.getOutcome() : null,
                            call != null ? call.getNote() : null,
                            call != null ? call.getCreatedAt() : null);
                })
                .toList();
        return new EmployeeProgressResponse(
                day.date(), day.today(), day.zone().getId(), member.getDisplayName(), items);
    }

    private record Day(LocalDate date, LocalDate today, ZoneId zone) {}

    private Day day(UUID userId, UUID tenantId, LocalDate requested) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_VIEW_ALL);
        return dayOf(tenantId, requested);
    }

    private Day dayOf(UUID tenantId, LocalDate requested) {
        ZoneId zone = clock.zoneOf(tenantId);
        LocalDate today = LocalDate.now(zone);
        LocalDate date = Objects.requireNonNullElse(requested, today);
        if (date.isAfter(today)) {
            throw new BadRequestException("Progress is not available for future dates");
        }
        return new Day(date, today, zone);
    }

    private List<LeadActivity> calls(UUID tenantId, Day day) {
        return activities(tenantId, day, LeadActivityType.CALL);
    }

    private List<LeadActivity> activities(UUID tenantId, Day day, LeadActivityType type) {
        Instant from = day.date().atStartOfDay(day.zone()).toInstant();
        Instant to = day.date().plusDays(1).atStartOfDay(day.zone()).toInstant();
        return activityRepository
                .findAllByTenantIdAndTypeAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAt(
                        tenantId, type, from, to);
    }

    private static TeamProgressResponse.Row row(
            TenantMembership member,
            List<LeadTask> tasks,
            List<LeadActivity> calls,
            List<LeadActivity> payments,
            List<Attendance> attendance,
            Integer overdue) {
        int done = (int) tasks.stream().filter(task -> task.getState() == TaskState.DONE).count();
        return new TeamProgressResponse.Row(
                member.getId(),
                member.getDisplayName(),
                attendance.isEmpty() ? null : attendance.get(0).getCheckInAt(),
                // Empty while the latest session is still open.
                attendance.isEmpty() ? null : attendance.get(attendance.size() - 1).getCheckOutAt(),
                tasks.size(),
                done,
                tasks.size() - done,
                overdue,
                (int) Stream.concat(
                                calls.stream()
                                        .filter(call -> call.getStatus() != null
                                                && call.getStatus().getCategory() == StatusCategory.WON),
                                payments.stream())
                        .map(LeadActivity::getLeadId)
                        .distinct()
                        .count(),
                calls.size(),
                calls.stream()
                        .collect(Collectors.groupingBy(LeadActivity::getOutcome, Collectors.counting())));
    }
}
