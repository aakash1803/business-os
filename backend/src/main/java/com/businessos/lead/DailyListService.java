package com.businessos.lead;

import com.businessos.common.ConflictException;
import org.springframework.beans.factory.annotation.Value;
import com.businessos.attendance.AttendanceRepository;
import com.businessos.attendance.Attendance;
import com.businessos.attendance.EmployeeCheckedIn;
import com.businessos.tenant.BusinessClock;
import com.businessos.tenant.MemberSuspended;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides which leads are on whose list each day. Every method that hands out leads first locks the
 * business, so two people checking in at once cannot receive the same one.
 */
@Service
@Profile("!test")
public class DailyListService {

    static final LocalTime NOON_CUT_OFF = LocalTime.NOON;

    /** Feature flag for sharing leads without the owner asking. */
    private final boolean automatic;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository membershipRepository;
    private final AttendanceRepository attendanceRepository;
    private final BusinessClock clock;
    private final LeadRepository leadRepository;
    private final LeadTaskRepository taskRepository;
    private final LeadActivityRepository activityRepository;
    private final LeadSettingsRepository settingsRepository;
    private final LeadDailyLimitRepository limitRepository;

    public DailyListService(
            TenantRepository tenantRepository,
            TenantMembershipRepository membershipRepository,
            AttendanceRepository attendanceRepository,
            BusinessClock clock,
            LeadRepository leadRepository,
            LeadTaskRepository taskRepository,
            LeadActivityRepository activityRepository,
            LeadSettingsRepository settingsRepository,
            LeadDailyLimitRepository limitRepository,
            @Value("${app.leads.auto-distribution:false}") boolean automatic) {
        this.automatic = automatic;
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
        this.attendanceRepository = attendanceRepository;
        this.clock = clock;
        this.leadRepository = leadRepository;
        this.taskRepository = taskRepository;
        this.activityRepository = activityRepository;
        this.settingsRepository = settingsRepository;
        this.limitRepository = limitRepository;
    }

    @EventListener
    @Transactional
    public void onCheckIn(EmployeeCheckedIn event) {
        if (automatic) {
            buildList(event.tenantId(), event.membershipId(), event.date());
        } else {
            // Promised calls show up even when nobody shares leads or assigns a calling task.
            lock(event.tenantId());
            addOwnLeads(
                    event.tenantId(),
                    event.membershipId(),
                    event.date(),
                    dailyLimit(event.tenantId(), event.membershipId()));
        }
    }

    /**
     * Builds an employee's list for a day: follow-ups due, then unfinished calls, then leads already
     * given to them, then new ones from the pool. Does nothing if they already have one.
     */
    @Transactional
    public void buildList(UUID tenantId, UUID membershipId, LocalDate date) {
        lock(tenantId);
        if (hasList(tenantId, membershipId, date)) {
            return;
        }
        int limit = limits(tenantId).apply(membershipId);
        int room = limit - addOwnLeads(tenantId, membershipId, date, limit);
        if (room <= 0) {
            return;
        }
        // An even share of what is left, counting everyone still waiting for today's list.
        long waiting = activeEmployees(tenantId).stream()
                .filter(member -> member.getId().equals(membershipId)
                        || (limits(tenantId).apply(member.getId()) > 0
                                && !hasList(tenantId, member.getId(), date)))
                .count();
        long pool = leadRepository.countPool(tenantId, date);
        int share = (int) Math.min(room, (pool + Math.max(waiting, 1) - 1) / Math.max(waiting, 1));
        if (share > 0) {
            leadRepository.findPool(tenantId, date, PageRequest.of(0, share))
                    .forEach(lead -> give(tenantId, lead, membershipId, date));
        }
    }

    /**
     * After the cut-off, moves today's follow-ups away from anyone who has not checked in, and shares
     * what is left in the pool among those who have. Runs once per business per day.
     */
    @Transactional
    public void runNoon(UUID tenantId, LocalDate date) {
        lock(tenantId);
        LeadSettings settings = settings(tenantId);
        if (date.equals(settings.getLastNoonRun())) {
            return;
        }
        List<TenantMembership> employees = activeEmployees(tenantId);
        List<UUID> present = present(tenantId, date, employees);
        if (present.isEmpty()) {
            return;
        }
        moveDueFollowUps(tenantId, date, employees, present);
        fillFromPool(tenantId, date, present);
        settings.markNoonRun(date);
    }

    /**
     * The owner's Generate button: builds or tops up today's list for everyone who has checked in.
     * From noon it also moves the follow-ups of those who have not.
     */
    @Transactional
    public GenerateResponse generate(UUID tenantId, LocalDate date, boolean afterCutOff) {
        lock(tenantId);
        List<TenantMembership> employees = activeEmployees(tenantId);
        List<UUID> present = present(tenantId, date, employees);
        if (present.isEmpty()) {
            throw new ConflictException("No one has checked in yet today");
        }
        Function<UUID, Integer> limits = limits(tenantId);
        present.forEach(id -> addOwnLeads(tenantId, id, date, limits.apply(id)));
        if (afterCutOff) {
            moveDueFollowUps(tenantId, date, employees, present);
        }
        fillFromPool(tenantId, date, present);
        return new GenerateResponse(
                employees.stream()
                        .filter(member -> present.contains(member.getId()))
                        .map(member -> new GenerateResponse.Employee(
                                member.getDisplayName(), listSize(tenantId, member.getId(), date)))
                        .toList(),
                leadRepository.countPool(tenantId, date));
    }

    /** Active employees who checked in on the day. */
    private List<UUID> present(UUID tenantId, LocalDate date, List<TenantMembership> employees) {
        Set<UUID> checkedIn = attendanceRepository
                .findAllByTenantIdAndWorkDateOrderByCheckInAt(tenantId, date)
                .stream()
                .map(Attendance::getMembershipId)
                .collect(Collectors.toSet());
        return employees.stream()
                .map(TenantMembership::getId)
                .filter(checkedIn::contains)
                .toList();
    }

    /** Runs the cut-off for a business if it is past noon there. */
    @Transactional
    public void runNoonIfDue(UUID tenantId, Instant now) {
        ZonedDateTime local = now.atZone(clock.zoneOf(tenantId));
        if (!local.toLocalTime().isBefore(NOON_CUT_OFF)) {
            runNoon(tenantId, local.toLocalDate());
        }
    }

    /** A suspended employee's open leads go back to the pool, keeping their history and dates. */
    @EventListener
    @Transactional
    public void onSuspended(MemberSuspended event) {
        lock(event.tenantId());
        for (Lead lead : leadRepository.findOpenAssigned(event.tenantId(), event.membershipId())) {
            taskRepository.findAllByLeadIdAndState(lead.getId(), TaskState.PENDING)
                    .forEach(LeadTask::move);
            lead.assignTo(null);
            record(event.tenantId(), lead, LeadActivityType.UNASSIGNED, null);
        }
    }

    /** Keeps today's lists right when the owner moves a lead by hand. */
    void reassigned(UUID tenantId, Lead lead, UUID membershipId) {
        taskRepository.findAllByLeadIdAndState(lead.getId(), TaskState.PENDING)
                .forEach(LeadTask::move);
        taskRepository.flush();
        LocalDate today = clock.today(tenantId);
        if (membershipId != null
                && lead.getStatus().isOpen()
                && hasList(tenantId, membershipId, today)) {
            taskRepository.save(
                    new LeadTask(tenantId, lead.getId(), membershipId, TaskKind.NEW, today));
        }
    }

    /** Puts a lead on someone's list as part of a calling task. False if a task already has it. */
    boolean putOnList(
            UUID tenantId, Lead lead, UUID membershipId, LocalDate date, UUID taskId) {
        List<LeadTask> pending =
                taskRepository.findAllByLeadIdAndState(lead.getId(), TaskState.PENDING);
        LeadTask listed = pending.stream()
                .filter(task -> task.getMembershipId().equals(membershipId)
                        && task.getDueDate().equals(date))
                .findFirst()
                .orElse(null);
        if (listed != null) {
            if (listed.getTaskId() != null) {
                return false;
            }
            listed.attachTo(taskId);
            return true;
        }
        pending.forEach(LeadTask::move);
        taskRepository.flush();
        if (!membershipId.equals(lead.getAssignedMembershipId())) {
            lead.assignTo(membershipId);
            record(tenantId, lead, LeadActivityType.ASSIGNED, membershipId);
        }
        lead.clearReview();
        LeadTask added = new LeadTask(tenantId, lead.getId(), membershipId, TaskKind.NEW, date);
        added.attachTo(taskId);
        taskRepository.save(added);
        return true;
    }

    /** Takes a cancelled task's numbers off the list; never-called ones go back to the pool. */
    void releaseTask(UUID tenantId, UUID taskId) {
        for (LeadTask task : taskRepository.findAllByTaskIdIn(List.of(taskId))) {
            if (task.getState() != TaskState.PENDING) {
                continue;
            }
            task.move();
            Lead lead = leadRepository.findById(task.getLeadId()).orElseThrow();
            if (lead.getStatus().getBuiltIn() == BuiltInStatus.NEW) {
                lead.assignTo(null);
                record(tenantId, lead, LeadActivityType.UNASSIGNED, null);
            }
        }
    }

    /** Follow-ups due, unfinished calls, then leads already given to them. Returns the list size. */
    private int addOwnLeads(UUID tenantId, UUID membershipId, LocalDate date, int limit) {
        List<Lead> assigned = leadRepository.findOpenAssigned(tenantId, membershipId);
        Map<UUID, LeadTask> unfinished = taskRepository
                .findAllByTenantIdAndMembershipIdAndState(tenantId, membershipId, TaskState.PENDING)
                .stream()
                .filter(task -> task.getDueDate().isBefore(date))
                .collect(Collectors.toMap(
                        LeadTask::getLeadId,
                        Function.identity(),
                        (first, second) -> second));
        // What is already on today's list stays; running again only adds what is missing.
        Set<UUID> listed = taskRepository
                .findAllByTenantIdAndMembershipIdAndDueDate(tenantId, membershipId, date)
                .stream()
                .filter(task -> task.getKind() != TaskKind.AD && task.isOnList())
                .map(LeadTask::getLeadId)
                .collect(Collectors.toCollection(HashSet::new));

        // Follow-ups are promises to a person, so all of them are listed even beyond the limit.
        for (Lead lead : assigned) {
            if (!listed.contains(lead.getId())
                    && lead.getNextFollowUpDate() != null
                    && !lead.getNextFollowUpDate().isAfter(date)) {
                add(tenantId, lead, membershipId, TaskKind.FOLLOW_UP, date, unfinished.get(lead.getId()));
                listed.add(lead.getId());
            }
        }
        List<Lead> carried = assigned.stream()
                .filter(lead -> !listed.contains(lead.getId()) && unfinished.containsKey(lead.getId()))
                .sorted(Comparator.comparing(lead -> unfinished.get(lead.getId()).getDueDate()))
                .toList();
        for (Lead lead : carried) {
            if (listed.size() >= limit) {
                break;
            }
            add(tenantId, lead, membershipId, TaskKind.CARRIED, date, unfinished.get(lead.getId()));
            listed.add(lead.getId());
        }
        for (Lead lead : assigned) {
            if (listed.size() >= limit) {
                break;
            }
            if (!listed.contains(lead.getId())
                    && !unfinished.containsKey(lead.getId())
                    && lead.getNextFollowUpDate() == null
                    && !hasPendingTask(lead.getId())) {
                add(tenantId, lead, membershipId, TaskKind.NEW, date, null);
                listed.add(lead.getId());
            }
        }
        return listed.size();
    }

    /** Gives today's follow-ups of anyone absent to those who are in. */
    private void moveDueFollowUps(
            UUID tenantId, LocalDate date, List<TenantMembership> employees, List<UUID> present) {
        Function<UUID, Integer> limits = limits(tenantId);
        Map<UUID, Integer> load = new HashMap<>();
        present.forEach(id -> load.put(id, listSize(tenantId, id, date)));

        for (TenantMembership absent : employees) {
            if (present.contains(absent.getId())) {
                continue;
            }
            for (Lead lead : leadRepository.findOpenAssigned(tenantId, absent.getId())) {
                if (lead.getNextFollowUpDate() == null || lead.getNextFollowUpDate().isAfter(date)) {
                    continue;
                }
                UUID receiver = leastLoaded(present, load);
                taskRepository.findAllByLeadIdAndState(lead.getId(), TaskState.PENDING)
                        .forEach(LeadTask::move);
                taskRepository.flush();
                lead.assignTo(receiver);
                record(tenantId, lead, LeadActivityType.ASSIGNED, receiver);
                taskRepository.save(new LeadTask(
                        tenantId, lead.getId(), receiver, TaskKind.FOLLOW_UP, date));
                load.merge(receiver, 1, Integer::sum);
                if (load.get(receiver) > limits.apply(receiver) && releaseNewLead(tenantId, receiver, date)) {
                    load.merge(receiver, -1, Integer::sum);
                }
            }
        }
    }

    /** Shares unassigned leads among those present until each reaches their count. */
    private void fillFromPool(UUID tenantId, LocalDate date, List<UUID> present) {
        Function<UUID, Integer> limits = limits(tenantId);
        Map<UUID, Integer> load = new HashMap<>();
        present.forEach(id -> load.put(id, listSize(tenantId, id, date)));
        List<UUID> withRoom = new ArrayList<>(present);
        withRoom.removeIf(id -> load.get(id) >= limits.apply(id));
        for (Lead lead : leadRepository.findPool(tenantId, date, PageRequest.of(0, 5000))) {
            if (withRoom.isEmpty()) {
                break;
            }
            UUID receiver = leastLoaded(withRoom, load);
            give(tenantId, lead, receiver, date);
            if (load.merge(receiver, 1, Integer::sum) >= limits.apply(receiver)) {
                withRoom.remove(receiver);
            }
        }
    }

    int dailyLimit(UUID tenantId, UUID membershipId) {
        return limits(tenantId).apply(membershipId);
    }

    LeadSettings settings(UUID tenantId) {
        return settingsRepository.findByTenantId(tenantId)
                .orElseGet(() -> settingsRepository.save(new LeadSettings(tenantId)));
    }

    void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE);
    }

    private Function<UUID, Integer> limits(UUID tenantId) {
        int fallback = settingsRepository.findByTenantId(tenantId)
                .map(LeadSettings::getDefaultDailyLimit)
                .orElse(LeadSettings.DEFAULT_DAILY_LIMIT);
        Map<UUID, Integer> own = limitRepository.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(
                        LeadDailyLimit::getMembershipId, LeadDailyLimit::getDailyLimit));
        return membershipId -> own.getOrDefault(membershipId, fallback);
    }

    private List<TenantMembership> activeEmployees(UUID tenantId) {
        return membershipRepository.findAllWithUserByTenantId(tenantId).stream()
                .filter(member -> member.getRole() != TenantRole.OWNER
                        && member.getStatus() == TenantMembershipStatus.ACTIVE
                        && !member.isOnboardingPending()
                        && !membershipRepository.hasRequiredTrainingLeft(member.getId()))
                .toList();
    }

    /** Ad leads and task leads added before check-in do not count as having a list. */
    private boolean hasList(UUID tenantId, UUID membershipId, LocalDate date) {
        return taskRepository
                .findAllByTenantIdAndMembershipIdAndDueDate(tenantId, membershipId, date)
                .stream()
                .anyMatch(task -> task.getKind() != TaskKind.AD && task.getTaskId() == null);
    }

    private int listSize(UUID tenantId, UUID membershipId, LocalDate date) {
        return (int) taskRepository
                .findAllByTenantIdAndMembershipIdAndDueDate(tenantId, membershipId, date)
                .stream()
                .filter(task -> task.getKind() != TaskKind.AD && task.isOnList())
                .count();
    }

    private boolean hasPendingTask(UUID leadId) {
        return !taskRepository.findAllByLeadIdAndState(leadId, TaskState.PENDING).isEmpty();
    }

    private void add(
            UUID tenantId,
            Lead lead,
            UUID membershipId,
            TaskKind kind,
            LocalDate date,
            LeadTask earlier) {
        if (earlier != null) {
            earlier.carry();
        }
        boolean alreadyListed = taskRepository
                .findAllByLeadIdAndState(lead.getId(), TaskState.PENDING)
                .stream()
                .anyMatch(task -> task.getDueDate().equals(date));
        if (!alreadyListed) {
            taskRepository.save(new LeadTask(tenantId, lead.getId(), membershipId, kind, date));
        }
    }

    private void give(UUID tenantId, Lead lead, UUID membershipId, LocalDate date) {
        lead.assignTo(membershipId);
        record(tenantId, lead, LeadActivityType.ASSIGNED, membershipId);
        add(tenantId, lead, membershipId, TaskKind.NEW, date, null);
    }

    /** Returns one untouched new lead to the pool, to make room for a follow-up. */
    private boolean releaseNewLead(UUID tenantId, UUID membershipId, LocalDate date) {
        for (LeadTask task : taskRepository
                .findAllByTenantIdAndMembershipIdAndDueDate(tenantId, membershipId, date)) {
            if (task.getKind() == TaskKind.NEW && task.getState() == TaskState.PENDING) {
                Lead lead = leadRepository.findById(task.getLeadId()).orElseThrow();
                task.move();
                lead.assignTo(null);
                record(tenantId, lead, LeadActivityType.UNASSIGNED, null);
                return true;
            }
        }
        return false;
    }

    private void record(UUID tenantId, Lead lead, LeadActivityType type, UUID membershipId) {
        activityRepository.save(new LeadActivity(tenantId, lead.getId(), type, membershipId));
    }

    private static UUID leastLoaded(List<UUID> candidates, Map<UUID, Integer> load) {
        return candidates.stream().min(Comparator.comparing(load::get)).orElseThrow();
    }
}
