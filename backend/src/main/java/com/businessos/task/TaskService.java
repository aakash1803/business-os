package com.businessos.task;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.lead.LeadService;
import com.businessos.tenant.BusinessClock;
import com.businessos.tenant.MemberSuspended;
import com.businessos.tenant.Permission;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Templates, giving out tasks, and employees working through them. */
@Service
@Profile("!test")
@Transactional
public class TaskService {

    private static final int MAX_POOL = 500;

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final BusinessClock clock;
    private final LeadService leadService;
    private final CustomerAuthorNames authorNames;
    private final TaskTemplateRepository templates;
    private final TaskRepository tasks;
    private final TaskEventRepository events;

    public TaskService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            BusinessClock clock,
            LeadService leadService,
            CustomerAuthorNames authorNames,
            TaskTemplateRepository templates,
            TaskRepository tasks,
            TaskEventRepository events) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.clock = clock;
        this.leadService = leadService;
        this.authorNames = authorNames;
        this.templates = templates;
        this.tasks = tasks;
        this.events = events;
    }

    // Templates

    @Transactional(readOnly = true)
    public List<TaskViews.Template> templates(UUID userId, UUID tenantId) {
        requireAssign(userId, tenantId);
        return templates.findAllByTenantIdOrderByPositionAscTitleAsc(tenantId).stream()
                .map(template -> new TaskViews.Template(
                        template.getId(), template.getTitle(), template.getKind(),
                        template.getFields(), template.getActions(),
                        template.getIncentive()))
                .toList();
    }

    /** {@code templateId} is null for a new template. The kind of a template never changes. */
    public void saveTemplate(
            UUID userId,
            UUID tenantId,
            UUID templateId,
            String title,
            WorkKind kind,
            List<TaskSpec.Field> fields,
            List<TaskSpec.Action> actions,
            BigDecimal incentive) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        String clean = requireText(title, 100, "a title");
        boolean taken = templates.findAllByTenantIdOrderByPositionAscTitleAsc(tenantId).stream()
                .anyMatch(other -> !other.getId().equals(templateId)
                        && other.getTitle().equalsIgnoreCase(clean));
        if (taken) {
            throw new ConflictException("There is already a task type with this title");
        }
        TaskTemplate template;
        if (templateId == null) {
            template = new TaskTemplate(tenantId, kind);
            // A new one goes at the end.
            template.moveTo(templates.findAllByTenantIdOrderByPositionAscTitleAsc(tenantId).stream()
                    .mapToInt(TaskTemplate::getPosition)
                    .max()
                    .orElse(-1) + 1);
        } else {
            template = template(tenantId, templateId);
        }
        if (fields.size() > 10 || actions.size() > 10) {
            throw new BadRequestException("Use at most 10 fields and 10 actions");
        }
        template.change(
                clean,
                fields.stream()
                        .map(field -> new TaskSpec.Field(
                                requireText(field.label(), 100, "a name for each field"),
                                field.kind() == null ? TaskSpec.FieldKind.TEXT : field.kind(),
                                field.required()))
                        .toList(),
                actions.stream()
                        .map(action -> new TaskSpec.Action(
                                requireText(action.name(), 100, "a name for each action"),
                                action.behaviour() == null
                                        ? TaskSpec.Behaviour.LOG
                                        : action.behaviour()))
                        .toList());
        template.setIncentive(requireIncentive(template.getKind(), incentive));
        templates.save(template);
    }

    public void reorderTemplates(UUID userId, UUID tenantId, List<UUID> templateIds) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        Map<UUID, TaskTemplate> all =
                templates.findAllByTenantIdOrderByPositionAscTitleAsc(tenantId).stream()
                        .collect(Collectors.toMap(TaskTemplate::getId, Function.identity()));
        if (templateIds.size() != all.size() || !all.keySet().equals(new HashSet<>(templateIds))) {
            throw new ConflictException("The task types have changed. Try again.");
        }
        for (int i = 0; i < templateIds.size(); i++) {
            all.get(templateIds.get(i)).moveTo(i);
        }
    }

    /** Tasks already given out keep their own copy. */
    public void deleteTemplate(UUID userId, UUID tenantId, UUID templateId) {
        requireAssign(userId, tenantId);
        templates.delete(template(tenantId, templateId));
    }

    // Giving out tasks

    @Transactional(readOnly = true)
    public List<TaskViews.Employee> employees(UUID userId, UUID tenantId) {
        requireAssign(userId, tenantId);
        return memberships.findAllWithUserByTenantId(tenantId).stream()
                .filter(TaskService::canTakeTasks)
                .map(member -> new TaskViews.Employee(member.getId(), member.getDisplayName()))
                .sorted(Comparator.comparing(
                        TaskViews.Employee::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** One employee's day, with whatever is still open from earlier days. */
    @Transactional(readOnly = true)
    public TaskViews.Day forEmployee(UUID userId, UUID tenantId, UUID membershipId, LocalDate date) {
        requireAssign(userId, tenantId);
        requireEmployee(tenantId, membershipId);
        LocalDate today = clock.today(tenantId);
        return day(tenantId, membershipId, date == null ? today : date, today);
    }

    /** What each employee had to do on a day, for whoever follows the team's progress. */
    @Transactional(readOnly = true)
    public List<TaskViews.MemberDay> team(UUID userId, UUID tenantId, LocalDate requested) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_VIEW_ALL);
        LocalDate today = clock.today(tenantId);
        LocalDate date = requested == null ? today : requested;
        return memberships.findAllWithUserByTenantId(tenantId).stream()
                .filter(TaskService::canTakeTasks)
                .map(member -> new TaskViews.MemberDay(
                        member.getId(),
                        day(tenantId, member.getId(), date, today).tasks().stream()
                                .filter(task -> task.status() != TaskStatus.CANCELLED)
                                .map(task -> new TaskViews.Item(
                                        task.id(), task.kind(), task.title(), task.status(),
                                        task.overdue(), task.total(), task.done()))
                                .toList()))
                .toList();
    }

    public TaskViews.Created create(
            UUID userId, UUID tenantId, TaskController.NewTask request) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        requireEmployee(tenantId, request.membershipId());
        LocalDate date = requireNotPast(tenantId, request.date());

        TaskTemplate template = request.templateId() == null
                ? null
                : template(tenantId, request.templateId());
        WorkKind kind = template != null ? template.getKind() : request.kind();
        if (kind == null) {
            throw new BadRequestException("Choose what kind of task this is");
        }
        int fromPool = request.fromPool() == null ? 0 : request.fromPool();
        if (fromPool < 0 || fromPool > MAX_POOL) {
            throw new BadRequestException("Take between 0 and " + MAX_POOL + " leads");
        }
        boolean hasNumbers = request.numbers() != null && !request.numbers().isBlank();
        if (kind == WorkKind.LEAD_CALLING && fromPool == 0 && !hasNumbers) {
            throw new BadRequestException("Take leads from the pool or paste numbers");
        }
        Task task = tasks.save(new Task(
                tenantId,
                request.membershipId(),
                template == null ? null : template.getId(),
                kind,
                template != null ? template.getTitle() : requireText(request.title(), 100, "a title"),
                optionalText(request.details(), 2000),
                values(template == null ? List.of() : template.getFields(), request.values()),
                template == null ? List.of() : template.getActions(),
                date,
                nextPosition(tenantId, request.membershipId(), date)));
        // A template's amount applies to its tasks; a one-off task sets its own.
        task.offer(requireIncentive(
                kind, template != null ? template.getIncentive() : request.incentive()));
        record(task, TaskEventType.ASSIGNED, null);

        if (kind != WorkKind.LEAD_CALLING) {
            return new TaskViews.Created(task.getId(), 0, 0);
        }
        tasks.flush();
        LeadService.Added added = leadService.putOnTask(
                tenantId, request.membershipId(), date, task.getId(), fromPool, request.numbers());
        if (added.added() == 0) {
            // Rolls the empty task back.
            throw new ConflictException("None of these numbers can be added, and the pool is empty");
        }
        return new TaskViews.Created(task.getId(), added.added(), added.skipped());
    }

    /** Changes what an unfinished task says. Who it is for and its numbers stay as they are. */
    public void change(UUID userId, UUID tenantId, UUID taskId, TaskController.TaskChange change) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        Task task = task(tenantId, taskId);
        requirePending(task);
        List<TaskSpec.Field> asked = task.getFields().stream()
                .map(field -> new TaskSpec.Field(field.label(), field.kind(), field.required()))
                .toList();
        task.change(
                requireText(change.title(), 100, "a title"),
                optionalText(change.details(), 2000),
                values(asked, change.values()));
        task.offer(requireIncentive(task.getKind(), change.incentive()));
        record(task, TaskEventType.EDITED, null);
    }

    /** Puts the tasks of one employee's day in the given order. */
    public void reorder(
            UUID userId, UUID tenantId, UUID membershipId, LocalDate date, List<UUID> taskIds) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        Map<UUID, Task> all = tasks
                .findAllByTenantIdAndMembershipIdAndDueDateOrderByPosition(
                        tenantId, membershipId, date)
                .stream()
                .collect(Collectors.toMap(Task::getId, Function.identity()));
        if (taskIds.size() != all.size() || !all.keySet().equals(new HashSet<>(taskIds))) {
            throw new ConflictException("The tasks have changed. Try again.");
        }
        for (int i = 0; i < taskIds.size(); i++) {
            all.get(taskIds.get(i)).moveTo(i);
        }
    }

    /**
     * Removes a task and its history. Numbers not yet called go back, and work from a sale waits to
     * be given out again. An approved incentive is money owed, so its task stays.
     */
    public void delete(UUID userId, UUID tenantId, UUID taskId) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        Task task = task(tenantId, taskId);
        if (task.getIncentiveState() == IncentiveState.APPROVED) {
            throw new ConflictException(
                    "An incentive was approved for this task, so it cannot be deleted");
        }
        if (task.getKind() == WorkKind.LEAD_CALLING) {
            leadService.releaseTask(tenantId, taskId);
        }
        tasks.delete(task);
    }

    /** Moves an unfinished general task to another day. */
    public void reschedule(UUID userId, UUID tenantId, UUID taskId, LocalDate date) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        Task task = task(tenantId, taskId);
        if (task.getKind() == WorkKind.LEAD_CALLING) {
            throw new ConflictException("Uncalled numbers carry over to the next list by themselves");
        }
        requirePending(task);
        LocalDate to = requireNotPast(tenantId, date);
        task.reschedule(to, nextPosition(tenantId, task.getMembershipId(), to));
        record(task, TaskEventType.MOVED, to.toString());
    }

    public void cancel(UUID userId, UUID tenantId, UUID taskId) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        Task task = task(tenantId, taskId);
        requirePending(task);
        task.setStatus(TaskStatus.CANCELLED);
        record(task, TaskEventType.CANCELLED, null);
        if (task.getKind() == WorkKind.LEAD_CALLING) {
            leadService.releaseTask(tenantId, taskId);
        }
    }

    /**
     * Gives the general tasks of the employee's last earlier day again. Titles already on the day are
     * left alone, so pressing twice adds nothing. Calling tasks need numbers and are not copied.
     */
    public int copyPrevious(UUID userId, UUID tenantId, UUID membershipId, LocalDate requested) {
        requireAssign(userId, tenantId);
        lock(tenantId);
        requireEmployee(tenantId, membershipId);
        LocalDate date = requireNotPast(tenantId, requested);
        LocalDate source = tasks
                .findFirstByTenantIdAndMembershipIdAndKindAndStatusNotAndDueDateBeforeOrderByDueDateDesc(
                        tenantId, membershipId, WorkKind.GENERAL, TaskStatus.CANCELLED, date)
                .map(Task::getDueDate)
                .orElseThrow(() -> new ConflictException("There is no earlier day to copy"));
        Set<String> present = tasks
                .findAllByTenantIdAndMembershipIdAndDueDateOrderByPosition(
                        tenantId, membershipId, date)
                .stream()
                .filter(task -> task.getStatus() != TaskStatus.CANCELLED)
                .map(Task::getTitle)
                .collect(Collectors.toSet());
        int position = nextPosition(tenantId, membershipId, date);
        int copied = 0;
        for (Task old : tasks.findAllByTenantIdAndMembershipIdAndDueDateOrderByPosition(
                tenantId, membershipId, source)) {
            if (old.getKind() != WorkKind.GENERAL
                    || old.isJobWork()
                    || old.getStatus() == TaskStatus.CANCELLED
                    || present.contains(old.getTitle())) {
                continue;
            }
            Task copy = tasks.save(new Task(
                    tenantId, membershipId, old.getTemplateId(), old.getKind(), old.getTitle(),
                    old.getDetails(), List.copyOf(old.getFields()), List.copyOf(old.getActions()),
                    date, position++));
            copy.offer(old.getIncentive());
            record(copy, TaskEventType.ASSIGNED, null);
            copied++;
        }
        return copied;
    }

    // Incentives

    /** A finished task whose incentive the owner has not decided. */
    public record Claim(
            UUID taskId, UUID membershipId, String title, LocalDate date, BigDecimal amount) {}

    @Transactional(readOnly = true)
    public List<Claim> incentiveClaims(UUID tenantId) {
        return tasks.findAllByTenantIdAndStatusAndIncentiveIsNotNullAndIncentiveStateIsNullOrderByDueDate(
                        tenantId, TaskStatus.DONE)
                .stream()
                .map(TaskService::claim)
                .toList();
    }

    /**
     * Records the owner's decision and returns what was claimed, or null if it had already been
     * decided the same way. The caller has checked the user is the owner and holds the lock.
     */
    public Claim decideIncentive(UUID tenantId, UUID taskId, IncentiveState decision) {
        Task task = task(tenantId, taskId);
        if (task.getIncentiveState() == decision) {
            return null;
        }
        if (task.getIncentiveState() != null
                || task.getStatus() != TaskStatus.DONE
                || task.getIncentive() == null) {
            throw new ConflictException("There is no incentive waiting for this task");
        }
        task.decide(decision);
        return claim(task);
    }

    private static Claim claim(Task task) {
        return new Claim(
                task.getId(), task.getMembershipId(), task.getTitle(), task.getDueDate(),
                task.getIncentive());
    }

    private static BigDecimal requireIncentive(WorkKind kind, BigDecimal amount) {
        if (amount == null) {
            return null;
        }
        if (kind != WorkKind.GENERAL) {
            throw new BadRequestException("Only general tasks can carry an incentive");
        }
        if (amount.signum() <= 0 || amount.scale() > 2
                || amount.precision() - amount.scale() > 8) {
            throw new BadRequestException("Enter a valid incentive amount");
        }
        return amount;
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> titles(Collection<UUID> taskIds) {
        return tasks.findAllById(taskIds).stream()
                .collect(Collectors.toMap(Task::getId, Task::getTitle));
    }

    // Job steps

    /** Gives one delivery step to an employee. The caller has checked the step is open. */
    public UUID createForJob(
            UUID userId, UUID tenantId, UUID membershipId, LocalDate requested,
            String title, String details) {
        requireAssign(userId, tenantId);
        requireEmployee(tenantId, membershipId);
        LocalDate date = requireNotPast(tenantId, requested);
        Task task = new Task(
                tenantId, membershipId, null, WorkKind.GENERAL, shorten(title, 100),
                shorten(details, 2000), List.of(), List.of(), date,
                nextPosition(tenantId, membershipId, date));
        task.markJobWork();
        tasks.save(task);
        record(task, TaskEventType.ASSIGNED, null);
        return task.getId();
    }

    /** Where a job's tasks stand, with who has each. */
    @Transactional(readOnly = true)
    public Map<UUID, Assigned> assigned(Collection<UUID> taskIds) {
        return tasks.findAllById(taskIds).stream()
                .collect(Collectors.toMap(
                        Task::getId,
                        task -> new Assigned(task.getMembershipId(), task.getStatus(),
                                task.getDueDate())));
    }

    public record Assigned(UUID membershipId, TaskStatus status, LocalDate date) {}

    private static String shorten(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }

    // Doing tasks

    /** The signed-in employee's tasks for today or an earlier day. */
    @Transactional(readOnly = true)
    public TaskViews.Day mine(UUID userId, UUID tenantId, LocalDate requested) {
        UUID membershipId = requireWorker(userId, tenantId).getId();
        LocalDate today = clock.today(tenantId);
        LocalDate date = requested == null ? today : requested;
        if (date.isAfter(today)) {
            throw new BadRequestException("Tasks for later days are not open yet");
        }
        return day(tenantId, membershipId, date, today);
    }

    public void setDone(UUID userId, UUID tenantId, UUID taskId, boolean done) {
        Task task = ownTask(userId, tenantId, taskId);
        if (task.getKind() == WorkKind.LEAD_CALLING) {
            throw new ConflictException("A calling task is done when every number has a result");
        }
        if (task.getStatus() == TaskStatus.CANCELLED) {
            throw new ConflictException("This task was cancelled");
        }
        if (done == (task.getStatus() == TaskStatus.DONE)) {
            return;
        }
        if (task.getIncentiveState() != null) {
            throw new ConflictException("The incentive for this task has already been decided");
        }
        if (done) {
            boolean missing = task.getFields().stream()
                    .anyMatch(field -> field.required() && field.value() == null);
            if (missing) {
                throw new ConflictException("A required detail is missing. Ask for it first.");
            }
        }
        task.setStatus(done ? TaskStatus.DONE : TaskStatus.PENDING);
        record(task, done ? TaskEventType.DONE : TaskEventType.REOPENED, null);
    }

    public void addNote(UUID userId, UUID tenantId, UUID taskId, String text) {
        record(ownTask(userId, tenantId, taskId), TaskEventType.NOTE,
                requireText(text, 2000, "a note"));
    }

    public void logAction(UUID userId, UUID tenantId, UUID taskId, String name) {
        Task task = ownTask(userId, tenantId, taskId);
        if (task.getActions().stream().noneMatch(action -> action.name().equals(name))) {
            throw new BadRequestException("This task has no such action");
        }
        record(task, TaskEventType.ACTION, name);
    }

    /** A suspended employee's open tasks come back to whoever gives them out. */
    @EventListener
    public void onSuspended(MemberSuspended event) {
        for (Task task : tasks.findAllByTenantIdAndMembershipIdAndStatus(
                event.tenantId(), event.membershipId(), TaskStatus.PENDING)) {
            task.setStatus(TaskStatus.CANCELLED);
            record(task, TaskEventType.CANCELLED, "The employee was suspended");
        }
    }

    private TaskViews.Day day(UUID tenantId, UUID membershipId, LocalDate date, LocalDate today) {
        List<Task> list = new ArrayList<>();
        if (date.equals(today)) {
            list.addAll(tasks
                    .findAllByTenantIdAndMembershipIdAndStatusAndDueDateBeforeOrderByDueDateAscPositionAsc(
                            tenantId, membershipId, TaskStatus.PENDING, today)
                    .stream()
                    // Uncalled numbers are carried onto the call list instead.
                    .filter(task -> task.getKind() == WorkKind.GENERAL)
                    .toList());
        }
        list.addAll(tasks.findAllByTenantIdAndMembershipIdAndDueDateOrderByPosition(
                tenantId, membershipId, date));
        List<UUID> ids = list.stream().map(Task::getId).toList();
        Map<UUID, LeadService.Progress> progress = leadService.taskProgress(ids);
        Map<UUID, List<TaskEvent>> history = ids.isEmpty()
                ? Map.of()
                : events.findAllByTaskIdInOrderByCreatedAt(ids).stream()
                        .collect(Collectors.groupingBy(TaskEvent::getTaskId));
        Map<UUID, String> names = authorNames.of(tenantId);
        return new TaskViews.Day(date, today, list.stream()
                .map(task -> view(task, progress.get(task.getId()), history, names, today))
                .toList());
    }

    private static TaskViews.View view(
            Task task,
            LeadService.Progress progress,
            Map<UUID, List<TaskEvent>> history,
            Map<UUID, String> names,
            LocalDate today) {
        int total = progress == null ? 0 : progress.total();
        int done = progress == null ? 0 : progress.done();
        TaskStatus status = task.getStatus();
        if (task.getKind() == WorkKind.LEAD_CALLING && status == TaskStatus.PENDING
                && total > 0 && done == total) {
            status = TaskStatus.DONE;
        }
        boolean overdue = task.getKind() == WorkKind.GENERAL
                && status == TaskStatus.PENDING
                && task.getDueDate().isBefore(today);
        return new TaskViews.View(
                task.getId(), task.getKind(), task.getTitle(), task.getDetails(), task.getFields(),
                task.getActions(), task.getDueDate(), status, overdue, total, done,
                history.getOrDefault(task.getId(), List.of()).stream()
                        .map(event -> new TaskViews.Event(
                                event.getType(), event.getText(), names.get(event.getCreatedBy()),
                                event.getCreatedAt()))
                        .toList(),
                task.getIncentive(), task.getIncentiveState());
    }

    /** The fields asked for, with the values typed for this task. */
    private static List<TaskSpec.FieldValue> values(List<TaskSpec.Field> asked, List<String> typed) {
        List<TaskSpec.FieldValue> values = new ArrayList<>();
        for (int i = 0; i < asked.size(); i++) {
            TaskSpec.Field field = asked.get(i);
            String value = typed != null && i < typed.size() ? optionalText(typed.get(i), 500) : null;
            if (value == null && field.required()) {
                throw new BadRequestException("Fill in " + field.label());
            }
            if (value != null) {
                requireKind(field, value);
            }
            values.add(new TaskSpec.FieldValue(field.label(), field.kind(), field.required(), value));
        }
        return values;
    }

    private static void requireKind(TaskSpec.Field field, String value) {
        boolean valid = true;
        try {
            switch (field.kind()) {
                case NUMBER -> new BigDecimal(value);
                case DATE -> LocalDate.parse(value);
                case LINK -> {
                    URI uri = URI.create(value);
                    valid = uri.getHost() != null
                            && ("https".equalsIgnoreCase(uri.getScheme())
                                    || "http".equalsIgnoreCase(uri.getScheme()));
                }
                case TEXT -> { }
            }
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            valid = false;
        }
        if (!valid) {
            throw new BadRequestException("Check the value of " + field.label());
        }
    }

    private static String requireText(String text, int max, String what) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > max) {
            throw new BadRequestException("Enter " + what + " of up to " + max + " characters");
        }
        return clean;
    }

    private static String optionalText(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return requireText(text, max, "text");
    }

    private void record(Task task, TaskEventType type, String text) {
        events.save(new TaskEvent(task.getTenantId(), task.getId(), type, text));
    }

    private int nextPosition(UUID tenantId, UUID membershipId, LocalDate date) {
        return tasks.findAllByTenantIdAndMembershipIdAndDueDateOrderByPosition(
                        tenantId, membershipId, date)
                .stream()
                .mapToInt(Task::getPosition)
                .max()
                .orElse(-1) + 1;
    }

    private LocalDate requireNotPast(UUID tenantId, LocalDate date) {
        LocalDate today = clock.today(tenantId);
        if (date == null || date.isBefore(today)) {
            throw new BadRequestException("Choose today or a later day");
        }
        return date;
    }

    private static void requirePending(Task task) {
        if (task.getStatus() != TaskStatus.PENDING) {
            throw new ConflictException("This task is already closed");
        }
    }

    private static boolean canTakeTasks(TenantMembership member) {
        return member.getRole() != TenantRole.OWNER
                && member.getStatus() == TenantMembershipStatus.ACTIVE;
    }

    private void requireEmployee(UUID tenantId, UUID membershipId) {
        memberships.findByIdAndTenantId(membershipId, tenantId)
                .filter(TaskService::canTakeTasks)
                .orElseThrow(() -> new BadRequestException("Choose an active employee"));
    }

    /** An active employee whose required training is done. */
    private TenantMembership requireWorker(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        TenantMembership member =
                memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow();
        if (member.getRole() == TenantRole.OWNER) {
            throw new AccessDeniedException("Owners do not have a task list");
        }
        if (memberships.hasRequiredTrainingLeft(member.getId())) {
            throw new AccessDeniedException("Finish your required training first");
        }
        return member;
    }

    private Task ownTask(UUID userId, UUID tenantId, UUID taskId) {
        UUID membershipId = requireWorker(userId, tenantId).getId();
        lock(tenantId);
        return tasks.findByIdAndTenantId(taskId, tenantId)
                .filter(task -> task.getMembershipId().equals(membershipId)
                        && !task.getDueDate().isAfter(clock.today(tenantId)))
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
    }

    private Task task(UUID tenantId, UUID taskId) {
        return tasks.findByIdAndTenantId(taskId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
    }

    private TaskTemplate template(UUID tenantId, UUID templateId) {
        return templates.findByIdAndTenantId(templateId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Task type not found"));
    }

    private void requireAssign(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.TASKS_ASSIGN);
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
