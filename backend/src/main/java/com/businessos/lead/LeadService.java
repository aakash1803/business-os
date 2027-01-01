package com.businessos.lead;

import com.businessos.tenant.Permission;
import org.springframework.security.access.AccessDeniedException;
import java.util.function.Function;
import java.util.Collection;
import java.util.Comparator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import com.businessos.tenant.BusinessClock;
import com.businessos.common.ConflictException;
import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.Customer;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.customer.CustomerRepository;
import com.businessos.customer.CustomerStatus;
import com.businessos.customer.CustomerType;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uploading, listing and assigning leads. The owner works with all of them; everyone else sees only
 * the leads assigned to them. Every lead is also a customer, so its history can be read from there.
 */
@Service
@Profile("!test")
public class LeadService {

    static final int MAX_NUMBERS_PER_UPLOAD = 5000;
    private static final int MAX_PAGE_SIZE = 100;
    static final int MAX_UNANSWERED_ATTEMPTS = 5;

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository membershipRepository;
    private final CustomerRepository customerRepository;
    private final CustomerAuthorNames authorNames;
    private final LeadRepository leadRepository;
    private final LeadActivityRepository activityRepository;
    private final LeadPaymentRepository paymentRepository;
    private final LeadImportRepository importRepository;
    private final LeadSettingsRepository settingsRepository;
    private final DailyListService dailyLists;
    private final BusinessClock clock;
    private final LeadTaskRepository taskRepository;
    private final LeadDailyLimitRepository limitRepository;
    private final LeadStatusRepository statusRepository;
    private final SaleTermsSource saleTerms;

    public LeadService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository membershipRepository,
            CustomerRepository customerRepository,
            CustomerAuthorNames authorNames,
            LeadRepository leadRepository,
            LeadActivityRepository activityRepository,
            LeadPaymentRepository paymentRepository,
            LeadImportRepository importRepository,
            DailyListService dailyLists,
            BusinessClock clock,
            LeadTaskRepository taskRepository,
            LeadDailyLimitRepository limitRepository,
            LeadSettingsRepository settingsRepository,
            LeadStatusRepository statusRepository,
            SaleTermsSource saleTerms) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
        this.customerRepository = customerRepository;
        this.authorNames = authorNames;
        this.leadRepository = leadRepository;
        this.activityRepository = activityRepository;
        this.paymentRepository = paymentRepository;
        this.importRepository = importRepository;
        this.dailyLists = dailyLists;
        this.clock = clock;
        this.taskRepository = taskRepository;
        this.limitRepository = limitRepository;
        this.settingsRepository = settingsRepository;
        this.statusRepository = statusRepository;
        this.saleTerms = saleTerms;
    }

    @Transactional
    public ImportLeadsResponse importNumbers(UUID userId, UUID tenantId, String numbers) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        Pasted pasted = parse(numbers);
        List<String> entries = pasted.entries();
        Set<String> phones = pasted.phones();
        List<String> invalid = pasted.invalid();
        int repeated = pasted.repeated();

        // One upload at a time for a business, so two cannot add the same number.
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        int duplicate = repeated;
        if (!phones.isEmpty()) {
            List<String> existing = leadRepository.findExistingPhones(tenantId, phones);
            duplicate += existing.size();
            existing.forEach(phones::remove);
        }
        addLeads(tenantId, phones, LeadSource.OWNER_UPLOAD);
        importRepository.save(new LeadImport(
                tenantId, entries.size(), phones.size(), duplicate, invalid.size()));
        return new ImportLeadsResponse(
                phones.size(), duplicate, invalid.size(), invalid.stream().limit(20).toList());
    }

    /** How many numbers a calling task got, and how many were left out. */
    public record Added(int added, int skipped) {}

    /** Numbers on a calling task that still count, and how many have a result. */
    public record Progress(int total, int done) {}

    /**
     * Puts leads on a calling task: the pasted numbers first, then the oldest from the pool. The
     * caller has already checked that the user may assign tasks.
     */
    @Transactional
    public Added putOnTask(
            UUID tenantId,
            UUID membershipId,
            LocalDate date,
            UUID taskId,
            int fromPool,
            String numbers) {
        dailyLists.lock(tenantId);
        int added = 0;
        int skipped = 0;
        Pasted pasted = parse(numbers == null ? "" : numbers);
        skipped += pasted.invalid().size() + pasted.repeated();
        if (!pasted.phones().isEmpty()) {
            Set<String> unknown = new LinkedHashSet<>(pasted.phones());
            leadRepository.findExistingPhones(tenantId, unknown).forEach(unknown::remove);
            addLeads(tenantId, unknown, LeadSource.OWNER_UPLOAD);
            for (String phone : pasted.phones()) {
                Lead lead = leadRepository.findByTenantIdAndPhone(tenantId, phone).orElseThrow();
                if (lead.getStatus().isOpen()
                        && dailyLists.putOnList(tenantId, lead, membershipId, date, taskId)) {
                    added++;
                } else {
                    skipped++;
                }
            }
        }
        if (fromPool > 0) {
            leadRepository.flush();
            for (Lead lead : leadRepository.findPool(tenantId, date, PageRequest.of(0, fromPool))) {
                if (dailyLists.putOnList(tenantId, lead, membershipId, date, taskId)) {
                    added++;
                }
            }
        }
        return new Added(added, skipped);
    }

    @Transactional(readOnly = true)
    public Map<UUID, Progress> taskProgress(Collection<UUID> taskIds) {
        if (taskIds.isEmpty()) {
            return Map.of();
        }
        return taskRepository.findAllByTaskIdIn(taskIds).stream()
                .filter(task -> task.getState() != TaskState.MOVED)
                .collect(Collectors.groupingBy(
                        LeadTask::getTaskId,
                        Collectors.collectingAndThen(
                                Collectors.toList(),
                                rows -> new Progress(
                                        rows.size(),
                                        (int) rows.stream()
                                                .filter(row -> row.getState() == TaskState.DONE)
                                                .count()))));
    }

    @Transactional
    public void releaseTask(UUID tenantId, UUID taskId) {
        dailyLists.lock(tenantId);
        dailyLists.releaseTask(tenantId, taskId);
    }

    @Transactional
    public void addNote(UUID userId, UUID tenantId, UUID leadId, String text) {
        log(userId, tenantId, leadId, LeadActivityType.NOTE, text, 2000);
    }

    /** Keeps a record that an action, such as sending the plan, was used on a lead. */
    @Transactional
    public void logAction(UUID userId, UUID tenantId, UUID leadId, String name) {
        log(userId, tenantId, leadId, LeadActivityType.ACTION, name, 100);
    }

    private void log(
            UUID userId, UUID tenantId, UUID leadId, LeadActivityType type, String text, int max) {
        Lead lead = requireWorkable(userId, tenantId, leadId);
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > max) {
            throw new BadRequestException("Enter up to " + max + " characters");
        }
        LeadActivity activity = new LeadActivity(tenantId, lead.getId(), type, null);
        activity.describe(clean);
        activityRepository.save(activity);
    }

    private record Pasted(
            List<String> entries, Set<String> phones, List<String> invalid, int repeated) {}

    /** Numbers as pasted, separated by new lines, commas or semicolons. */
    private static Pasted parse(String numbers) {
        List<String> entries = numbers.lines()
                .flatMap(line -> java.util.Arrays.stream(line.split("[,;\\t]")))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .toList();
        if (entries.size() > MAX_NUMBERS_PER_UPLOAD) {
            throw new BadRequestException(
                    "Upload at most " + MAX_NUMBERS_PER_UPLOAD + " numbers at a time");
        }
        Set<String> phones = new LinkedHashSet<>();
        List<String> invalid = new ArrayList<>();
        int repeated = 0;
        for (String entry : entries) {
            var phone = PhoneNumbers.normalize(entry);
            if (phone.isEmpty()) {
                invalid.add(entry);
            } else if (!phones.add(phone.get())) {
                repeated++;
            }
        }
        return new Pasted(entries, phones, invalid, repeated);
    }

    @Transactional(readOnly = true)
    public Page<LeadResponse> list(
            UUID userId,
            UUID tenantId,
            UUID assignee,
            boolean pool,
            boolean review,
            String search,
            int page,
            int size) {
        if (!tenantService.hasPermission(userId, tenantId, Permission.LEADS_VIEW_ALL)) {
            // Whatever was asked for, they get only their own leads.
            assignee = membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                    .orElseThrow()
                    .getId();
            pool = false;
            requireTrained(assignee);
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Invalid page");
        }
        String digits = search == null ? "" : search.replaceAll("[^0-9]", "");
        Map<UUID, String> names = memberNames(tenantId);
        return leadRepository
                .search(
                        tenantId,
                        assignee,
                        pool,
                        "%" + digits + "%",
                        review,
                        PageRequest.of(page, size, Sort.by("createdAt").descending().and(Sort.by("id"))))
                .map(lead -> toResponse(lead, names));
    }

    @Transactional(readOnly = true)
    public List<LeadAssignee> assignees(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        return membershipRepository.findAllWithUserByTenantId(tenantId).stream()
                .filter(LeadService::canHoldLeads)
                .map(member -> new LeadAssignee(member.getId(), member.getDisplayName()))
                .toList();
    }

    @Transactional
    public void assign(UUID userId, UUID tenantId, List<UUID> leadIds, UUID membershipId) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        if (membershipId != null) {
            membershipRepository.findByIdAndTenantId(membershipId, tenantId)
                    .filter(LeadService::canHoldLeads)
                    .orElseThrow(() -> new BadRequestException("Choose an active employee"));
        }
        Set<UUID> ids = new LinkedHashSet<>(leadIds);
        List<Lead> leads = leadRepository.findAllForUpdate(tenantId, ids);
        if (leads.size() != ids.size()) {
            throw new ResourceNotFoundException("Lead not found");
        }
        for (Lead lead : leads) {
            if (java.util.Objects.equals(lead.getAssignedMembershipId(), membershipId)
                    && !lead.isNeedsReview()) {
                continue;
            }
            lead.assignTo(membershipId);
            lead.clearReview();
            dailyLists.reassigned(tenantId, lead, membershipId);
            activityRepository.save(new LeadActivity(
                    tenantId,
                    lead.getId(),
                    membershipId != null ? LeadActivityType.ASSIGNED : LeadActivityType.UNASSIGNED,
                    membershipId));
        }
    }

    /** Readable by every member, like the customer it belongs to. */
    @Transactional(readOnly = true)
    public LeadHistoryResponse historyForCustomer(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerRepository.findByIdAndTenantId(customerId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        Lead lead = leadRepository
                .findFirstByTenantIdAndCustomerIdOrderByCreatedAt(tenantId, customerId)
                .orElse(null);
        if (lead == null) {
            return new LeadHistoryResponse(null, List.of());
        }
        Map<UUID, String> members = memberNames(tenantId);
        Map<UUID, String> users = authorNames.of(tenantId);
        return new LeadHistoryResponse(
                toResponse(lead, members),
                activityRepository.findAllByLeadIdOrderByCreatedAtDesc(lead.getId()).stream()
                        .map(activity -> new LeadHistoryResponse.Entry(
                                activity.getType(),
                                members.get(activity.getMembershipId()),
                                users.get(activity.getCreatedBy()),
                                activity.getCreatedAt(),
                                activity.getOutcome(),
                                LeadStatusView.of(activity.getStatus()),
                                activity.getFollowUpDate(),
                                activity.getNote(),
                                activity.getAmount()))
                        .toList());
    }

    /** One lead, for its owner of the moment or the business owner. */
    @Transactional(readOnly = true)
    public LeadResponse get(UUID userId, UUID tenantId, UUID leadId) {
        boolean seesAll =
                tenantService.hasPermission(userId, tenantId, Permission.LEADS_VIEW_ALL);
        Lead lead = seesAll
                ? leadRepository.findByIdAndTenantId(leadId, tenantId)
                        .orElseThrow(() -> new ResourceNotFoundException("Lead not found"))
                : requireWorkable(userId, tenantId, leadId);
        return toResponse(lead, memberNames(tenantId));
    }

    @Transactional
    public LeadResponse recordCall(
            UUID userId, UUID tenantId, UUID leadId, RecordCallRequest request) {
        dailyLists.lock(tenantId);
        Lead lead = requireWorkable(userId, tenantId, leadId);
        if (lead.getStatus().getCategory() == StatusCategory.DO_NOT_CONTACT) {
            throw new ConflictException("This number is marked do not contact");
        }
        LocalDate today = clock.today(tenantId);
        LocalDate followUp = request.followUpDate();
        if (followUp != null && !followUp.isAfter(today)) {
            throw new BadRequestException("Choose a follow-up date after today");
        }

        boolean reviewBefore = lead.isNeedsReview();
        switch (request.outcome()) {
            case CONNECTED -> {
                LeadStatus status = chosenStatus(tenantId, request.statusId());
                boolean open = status.isOpen();
                if (open && followUp == null) {
                    throw new BadRequestException("Choose a follow-up date");
                }
                lead.answered(status, open ? followUp : null);
            }
            case NO_ANSWER, BUSY, SWITCHED_OFF -> {
                if (!lead.getStatus().isOpen()) {
                    throw new BadRequestException("This lead is closed");
                }
                lead.unanswered(
                        followUp != null ? followUp : today.plusDays(1), MAX_UNANSWERED_ATTEMPTS);
            }
            case WRONG_NUMBER -> lead.markWrongNumber(builtIn(tenantId, BuiltInStatus.INVALID));
        }
        String note = request.note() == null || request.note().isBlank()
                ? null
                : request.note().trim();
        activityRepository.save(LeadActivity.call(lead, tenantId, request.outcome(), note));
        if (lead.isNeedsReview() && !reviewBefore) {
            activityRepository.save(
                    new LeadActivity(tenantId, lead.getId(), LeadActivityType.NEEDS_REVIEW, null));
        }
        finishTasks(leadId, today);
        leadRepository.flush();
        return toResponse(lead, memberNames(tenantId));
    }

    /**
     * The client has paid. The lead is converted now; the money counts once the payment is verified.
     */
    @Transactional
    public LeadResponse recordPayment(
            UUID userId, UUID tenantId, UUID leadId, RecordPaymentRequest request) {
        dailyLists.lock(tenantId);
        Lead lead = requireWorkable(userId, tenantId, leadId);
        // Also what stops a second tap from counting the same money twice.
        if (!lead.getStatus().isOpen()) {
            throw new ConflictException("This lead is closed");
        }
        SaleTerms terms = null;
        if (request.planId() != null) {
            terms = saleTerms.termsFor(tenantId, request.planId());
        } else if (saleTerms.hasPlans(tenantId)) {
            throw new BadRequestException("Choose the plan the client bought");
        }
        BigDecimal amount = request.amount() != null || terms == null
                ? request.amount()
                : terms.price();
        if (amount == null) {
            throw new BadRequestException("Amount is required");
        }
        String reference = request.reference() == null ? "" : request.reference().strip();
        if (reference.isEmpty()) {
            throw new BadRequestException("Enter the UPI reference, or how the client paid");
        }
        LocalDate today = clock.today(tenantId);
        // The seller is whoever the lead belongs to, even if the owner typed it in.
        paymentRepository.save(new LeadPayment(
                tenantId, leadId, amount, today, terms,
                lead.getAssignedMembershipId(), lead.getStatus().getId(), reference));
        LeadActivity activity = LeadActivity.payment(tenantId, leadId, amount);
        activity.describe(request.note());
        activityRepository.save(activity);
        lead.answered(builtIn(tenantId, BuiltInStatus.CONVERTED), null);
        finishTasks(leadId, today);
        leadRepository.flush();
        return toResponse(lead, memberNames(tenantId));
    }

    /**
     * The client has paid for work already agreed. The caller has checked who is asking, and that
     * this work is not paid for yet.
     */
    @Transactional
    public LeadPayment recordAgreedPayment(
            UUID tenantId, UUID leadId, SaleTerms terms, BigDecimal amount, String reference) {
        dailyLists.lock(tenantId);
        Lead lead = leadRepository.findByIdAndTenantId(leadId, tenantId).orElseThrow();
        boolean waiting = paymentRepository.findAllByLeadId(leadId).stream()
                .anyMatch(payment -> payment.getStatus() == PaymentStatus.REPORTED);
        if (waiting) {
            throw new ConflictException("A payment for this client is already waiting to be confirmed");
        }
        LocalDate today = clock.today(tenantId);
        LeadPayment payment = paymentRepository.save(new LeadPayment(
                tenantId, leadId, amount, today, terms,
                lead.getAssignedMembershipId(), lead.getStatus().getId(), reference));
        activityRepository.save(LeadActivity.payment(tenantId, leadId, amount));
        lead.answered(builtIn(tenantId, BuiltInStatus.CONVERTED), null);
        finishTasks(leadId, today);
        return payment;
    }

    /**
     * Puts a lead back to work after its payment was rejected. The caller has checked the user is
     * the owner.
     */
    @Transactional
    public void reopenAfterRejection(LeadPayment payment) {
        UUID tenantId = payment.getTenantId();
        Lead lead = leadRepository.findByIdAndTenantId(payment.getLeadId(), tenantId).orElseThrow();
        String reason = payment.getRejectReason();
        LeadActivity note =
                new LeadActivity(tenantId, lead.getId(), LeadActivityType.NOTE, null);
        note.describe("Payment rejected" + (reason == null ? "" : ": " + reason));
        activityRepository.save(note);
        boolean otherPayment = paymentRepository.findAllByLeadId(lead.getId()).stream()
                .anyMatch(other -> !other.getId().equals(payment.getId())
                        && other.getStatus() != PaymentStatus.REJECTED);
        if (otherPayment
                || payment.getPreviousStatusId() == null
                || lead.getStatus().getBuiltIn() != BuiltInStatus.CONVERTED) {
            return;
        }
        statusRepository.findByIdAndTenantId(payment.getPreviousStatusId(), tenantId)
                .ifPresent(previous ->
                        lead.answered(previous, clock.today(tenantId).plusDays(1)));
    }

    /** Work today does not finish an earlier day's task, which was left undone. */
    private void finishTasks(UUID leadId, LocalDate today) {
        for (LeadTask task : taskRepository.findAllByLeadIdAndState(leadId, TaskState.PENDING)) {
            if (task.getDueDate().isBefore(today)) {
                task.carry();
            } else {
                task.complete();
            }
        }
    }

    /** A number that messaged the employee from an advertisement. */
    @Transactional
    public LeadResponse addAdLead(UUID userId, UUID tenantId, String rawPhone) {
        UUID membershipId = requireEmployee(userId, tenantId);
        String phone = PhoneNumbers.normalize(rawPhone)
                .orElseThrow(() -> new BadRequestException("Enter a valid phone number"));
        dailyLists.lock(tenantId);
        Lead lead = leadRepository.findByTenantIdAndPhone(tenantId, phone).orElse(null);
        if (lead == null) {
            addLeads(tenantId, new LinkedHashSet<>(List.of(phone)), LeadSource.AD_WHATSAPP);
            lead = leadRepository.findByTenantIdAndPhone(tenantId, phone).orElseThrow();
        } else if (lead.getAssignedMembershipId() != null
                && !lead.getAssignedMembershipId().equals(membershipId)) {
            throw new ConflictException("This number is already with "
                    + memberNames(tenantId).get(lead.getAssignedMembershipId()));
        }
        if (!membershipId.equals(lead.getAssignedMembershipId())) {
            lead.assignTo(membershipId);
            lead.clearReview();
            activityRepository.save(new LeadActivity(
                    tenantId, lead.getId(), LeadActivityType.ASSIGNED, membershipId));
        }
        if (lead.getStatus().isOpen()
                && taskRepository.findAllByLeadIdAndState(lead.getId(), TaskState.PENDING).isEmpty()) {
            taskRepository.save(new LeadTask(
                    tenantId, lead.getId(), membershipId, TaskKind.AD, clock.today(tenantId)));
        }
        leadRepository.flush();
        return toResponse(lead, memberNames(tenantId));
    }

    @Transactional(readOnly = true)
    public TodayResponse today(UUID userId, UUID tenantId) {
        UUID membershipId = requireEmployee(userId, tenantId);
        LocalDate date = clock.today(tenantId);
        Map<UUID, String> names = memberNames(tenantId);
        List<LeadTask> tasks = taskRepository
                .findAllByTenantIdAndMembershipIdAndDueDate(tenantId, membershipId, date)
                .stream()
                .filter(LeadTask::isOnList)
                .sorted(Comparator.comparing(LeadTask::getKind)
                        .thenComparing(LeadTask::getCreatedAt)
                        .thenComparing(LeadTask::getId))
                .toList();
        Map<UUID, Lead> leads = leadRepository
                .findAllById(tasks.stream().map(LeadTask::getLeadId).toList())
                .stream()
                .collect(Collectors.toMap(Lead::getId, Function.identity()));
        Map<UUID, LeadActivity> lastCall = new HashMap<>();
        Map<UUID, String> lastNote = new HashMap<>();
        if (!leads.isEmpty()) {
            // Oldest first, so the latest wins.
            for (LeadActivity activity :
                    activityRepository.findAllByLeadIdInOrderByCreatedAt(leads.keySet())) {
                if (activity.getType() == LeadActivityType.CALL) {
                    lastCall.put(activity.getLeadId(), activity);
                }
                if ((activity.getType() == LeadActivityType.CALL
                                || activity.getType() == LeadActivityType.NOTE)
                        && activity.getNote() != null) {
                    lastNote.put(activity.getLeadId(), activity.getNote());
                }
            }
        }
        return new TodayResponse(
                date,
                tasks.size(),
                (int) tasks.stream().filter(task -> task.getState() == TaskState.DONE).count(),
                tasks.stream()
                        .map(task -> new TodayResponse.Item(
                                task.getKind(),
                                task.getState(),
                                toResponse(leads.get(task.getLeadId()), names),
                                lastCall.containsKey(task.getLeadId())
                                        ? lastCall.get(task.getLeadId()).getOutcome()
                                        : null,
                                lastNote.get(task.getLeadId())))
                        .toList());
    }

    @Transactional
    public GenerateResponse generate(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        ZonedDateTime now = ZonedDateTime.now(clock.zoneOf(tenantId));
        return dailyLists.generate(
                tenantId,
                now.toLocalDate(),
                !now.toLocalTime().isBefore(DailyListService.NOON_CUT_OFF));
    }

    @Transactional(readOnly = true)
    public LeadLimits limits(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        Map<UUID, Integer> own = limitRepository.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(
                        LeadDailyLimit::getMembershipId, LeadDailyLimit::getDailyLimit));
        int fallback = settingsRepository.findByTenantId(tenantId)
                .map(LeadSettings::getDefaultDailyLimit)
                .orElse(LeadSettings.DEFAULT_DAILY_LIMIT);
        return new LeadLimits(
                fallback,
                membershipRepository.findAllWithUserByTenantId(tenantId).stream()
                        .filter(LeadService::canHoldLeads)
                        .map(member -> new LeadLimits.Employee(
                                member.getId(), member.getDisplayName(), own.get(member.getId())))
                        .toList());
    }

    /** Applies from each person's next list. */
    @Transactional
    public LeadLimits updateLimits(UUID userId, UUID tenantId, LeadLimits request) {
        tenantService.requirePermission(userId, tenantId, Permission.LEADS_MANAGE);
        dailyLists.lock(tenantId);
        dailyLists.settings(tenantId).setDefaultDailyLimit(request.defaultLimit());
        Map<UUID, LeadDailyLimit> existing = limitRepository.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(LeadDailyLimit::getMembershipId, Function.identity()));
        for (LeadLimits.Employee employee : request.employees()) {
            membershipRepository.findByIdAndTenantId(employee.membershipId(), tenantId)
                    .filter(LeadService::canHoldLeads)
                    .orElseThrow(() -> new BadRequestException("Choose an active employee"));
            LeadDailyLimit current = existing.get(employee.membershipId());
            if (employee.limit() == null) {
                if (current != null) {
                    limitRepository.delete(current);
                }
            } else if (current == null) {
                limitRepository.save(
                        new LeadDailyLimit(tenantId, employee.membershipId(), employee.limit()));
            } else {
                current.setDailyLimit(employee.limit());
            }
        }
        limitRepository.flush();
        return limits(userId, tenantId);
    }

    private void requireTrained(UUID membershipId) {
        if (membershipRepository.hasRequiredTrainingLeft(membershipId)) {
            throw new AccessDeniedException("Finish your required training first");
        }
    }

    private UUID requireEmployee(UUID userId, UUID tenantId) {
        if (tenantService.requireActiveMembership(userId, tenantId) == TenantRole.OWNER) {
            throw new AccessDeniedException("Owners do not have a daily list");
        }
        UUID membershipId =
                membershipRepository.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        requireTrained(membershipId);
        return membershipId;
    }

    /** Someone else's lead is reported as missing, so its existence is not revealed. */
    private Lead requireWorkable(UUID userId, UUID tenantId, UUID leadId) {
        TenantRole role = tenantService.requireActiveMembership(userId, tenantId);
        Lead lead = leadRepository.findByIdAndTenantId(leadId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Lead not found"));
        if (role != TenantRole.OWNER) {
            UUID membershipId =
                    membershipRepository.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
            if (!membershipId.equals(lead.getAssignedMembershipId())) {
                throw new ResourceNotFoundException("Lead not found");
            }
            requireTrained(membershipId);
        }
        return lead;
    }

    /** What other work on a lead needs to know about it. */
    public record WorkLead(UUID id, String phone, String name, StatusCategory category) {}

    /** The lead, for someone allowed to work it. */
    @Transactional(readOnly = true)
    public WorkLead requireForWork(UUID userId, UUID tenantId, UUID leadId) {
        return workLead(requireWorkable(userId, tenantId, leadId));
    }

    /**
     * The lead behind work added by hand. A number not seen before becomes a lead: the employee's
     * own, or unassigned when the owner adds it. Someone else's lead is not taken over.
     */
    public UUID leadForManualWork(UUID userId, UUID tenantId, String rawPhone) {
        TenantRole role = tenantService.requireActiveMembership(userId, tenantId);
        UUID member = role == TenantRole.OWNER
                ? null
                : membershipRepository.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        if (member != null) {
            requireTrained(member);
        }
        String phone = PhoneNumbers.normalize(rawPhone)
                .orElseThrow(() -> new BadRequestException("Enter a valid phone number"));
        dailyLists.lock(tenantId);
        Lead lead = leadRepository.findByTenantIdAndPhone(tenantId, phone).orElse(null);
        if (lead == null) {
            addLeads(
                    tenantId, new LinkedHashSet<>(List.of(phone)),
                    member == null ? LeadSource.OWNER_UPLOAD : LeadSource.AD_WHATSAPP);
            lead = leadRepository.findByTenantIdAndPhone(tenantId, phone).orElseThrow();
        } else if (member != null && lead.getAssignedMembershipId() != null
                && !lead.getAssignedMembershipId().equals(member)) {
            throw new ConflictException("This number is already with "
                    + memberNames(tenantId).get(lead.getAssignedMembershipId()));
        }
        if (member != null && !member.equals(lead.getAssignedMembershipId())) {
            lead.assignTo(member);
            lead.clearReview();
            activityRepository.save(new LeadActivity(
                    tenantId, lead.getId(), LeadActivityType.ASSIGNED, member));
        }
        leadRepository.flush();
        return lead.getId();
    }

    /** The latest payment on a lead, as its seller may see it. */
    public record PaymentState(
            UUID id,
            PaymentStatus status,
            BigDecimal amount,
            String planName,
            String reference,
            Instant at,
            String rejectReason) {}

    @Transactional(readOnly = true)
    public Optional<PaymentState> latestPayment(UUID userId, UUID tenantId, UUID leadId) {
        requireWorkable(userId, tenantId, leadId);
        return latestPayment(leadId);
    }

    /** The caller has checked access. */
    @Transactional(readOnly = true)
    public Optional<PaymentState> latestPayment(UUID leadId) {
        return paymentRepository.findAllByLeadId(leadId).stream()
                .max(Comparator.comparing(LeadPayment::getCreatedAt))
                .map(payment -> new PaymentState(
                        payment.getId(),
                        payment.getStatus(),
                        payment.getAmount(),
                        payment.getTerms() == null ? null : payment.getTerms().planName(),
                        payment.getReference(),
                        payment.getCreatedAt(),
                        payment.getRejectReason()));
    }

    /** Who a lead is, for work already given to someone. The caller has checked access. */
    @Transactional(readOnly = true)
    public WorkLead clientOf(UUID tenantId, UUID leadId) {
        return workLead(leadRepository.findByIdAndTenantId(leadId, tenantId).orElseThrow());
    }

    /** Which of these leads are assigned to this person. */
    @Transactional(readOnly = true)
    public List<WorkLead> assignedTo(UUID userId, UUID tenantId, Collection<UUID> leadIds) {
        UUID membershipId = requireEmployee(userId, tenantId);
        // A membership belongs to one business, so this also keeps to this tenant.
        return leadRepository.findAllById(leadIds).stream()
                .filter(lead -> membershipId.equals(lead.getAssignedMembershipId()))
                .map(this::workLead)
                .toList();
    }

    private WorkLead workLead(Lead lead) {
        String name = customerRepository.findById(lead.getCustomerId())
                .map(Customer::getDisplayName)
                .orElse(lead.getPhone());
        return new WorkLead(
                lead.getId(), lead.getPhone(), name, lead.getStatus().getCategory());
    }

    /** Creates a lead for each number, with a customer for any number that has none. */
    private void addLeads(UUID tenantId, Set<String> phones, LeadSource source) {
        if (phones.isEmpty()) {
            return;
        }
        Map<String, UUID> customers = new HashMap<>();
        Set<String> digits =
                phones.stream().map(PhoneNumbers::lastTenDigits).collect(Collectors.toSet());
        // Oldest first, so the oldest customer with a number is the one linked.
        for (Customer customer : customerRepository.findAllByPhoneDigits(tenantId, digits)) {
            PhoneNumbers.normalize(customer.getPhone())
                    .ifPresent(phone -> customers.putIfAbsent(phone, customer.getId()));
        }
        LeadStatus start = builtIn(tenantId, BuiltInStatus.NEW);
        for (String phone : phones) {
            UUID customerId = customers.get(phone);
            if (customerId == null) {
                Customer customer =
                        new Customer(tenantId, CustomerType.PERSON, phone, CustomerStatus.ACTIVE);
                customer.setPhone(phone);
                customerId = customerRepository.save(customer).getId();
            }
            Lead lead = leadRepository.save(
                    new Lead(tenantId, phone, source, customerId, start));
            activityRepository.save(
                    new LeadActivity(tenantId, lead.getId(), LeadActivityType.ADDED, null));
        }
    }

    private LeadStatus builtIn(UUID tenantId, BuiltInStatus which) {
        return statusRepository.findByTenantIdAndBuiltIn(tenantId, which).orElseThrow();
    }

    /** New and invalid are set by the app, never chosen after a call. */
    private LeadStatus chosenStatus(UUID tenantId, UUID statusId) {
        if (statusId == null) {
            throw new BadRequestException("Choose where this lead stands now");
        }
        return statusRepository.findByIdAndTenantId(statusId, tenantId)
                .filter(status -> !status.isRetired()
                        && status.getBuiltIn() != BuiltInStatus.NEW
                        && status.getCategory() != StatusCategory.INVALID)
                .orElseThrow(() -> new BadRequestException("Choose where this lead stands now"));
    }

    private static boolean canHoldLeads(TenantMembership member) {
        return member.getRole() != TenantRole.OWNER
                && member.getStatus() == TenantMembershipStatus.ACTIVE;
    }

    private Map<UUID, String> memberNames(UUID tenantId) {
        Map<UUID, String> names = new HashMap<>();
        membershipRepository.findAllWithUserByTenantId(tenantId)
                .forEach(member -> names.put(member.getId(), member.getDisplayName()));
        return names;
    }

    static LeadResponse toResponse(Lead lead, Map<UUID, String> names) {
        return new LeadResponse(
                lead.getId(),
                lead.getPhone(),
                lead.getSource(),
                LeadStatusView.of(lead.getStatus()),
                lead.getAssignedMembershipId(),
                names.get(lead.getAssignedMembershipId()),
                lead.getCustomerId(),
                lead.getNextFollowUpDate(),
                lead.getUnansweredAttempts(),
                lead.isNeedsReview(),
                lead.getCreatedAt());
    }
}
