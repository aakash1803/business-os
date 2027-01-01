package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.files.FileContent;
import com.businessos.files.LeadImageStore;
import com.businessos.lead.LeadPayment;
import com.businessos.lead.LeadPaymentRepository;
import com.businessos.lead.LeadRepository;
import com.businessos.lead.LeadService;
import com.businessos.lead.PaymentStatus;
import com.businessos.lead.SaleTerms;
import com.businessos.paypage.BillingPlan;
import com.businessos.paypage.BillingPlanRepository;
import com.businessos.task.TaskService;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * The shared work board. Everyone in the business sees every card, moves it and ticks off its
 * services. Money is recorded only by the owner, the card's assignee or whoever has the lead.
 */
@Service
@Profile("!test")
@Transactional
public class WorkService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final CustomerAuthorNames authorNames;
    private final LeadService leadService;
    private final LeadPaymentRepository payments;
    private final LeadRepository leads;
    private final TaskService taskService;
    private final BillingPlanRepository plans;
    private final OfferingRepository offerings;
    private final PlanCatalogue catalogue;
    private final SalesService sales;
    private final JobRepository jobs;
    private final JobStepRepository steps;
    private final JobEventRepository events;
    private final LeadImageStore images;

    public WorkService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            CustomerAuthorNames authorNames,
            LeadService leadService,
            LeadPaymentRepository payments,
            LeadRepository leads,
            TaskService taskService,
            BillingPlanRepository plans,
            OfferingRepository offerings,
            PlanCatalogue catalogue,
            SalesService sales,
            JobRepository jobs,
            JobStepRepository steps,
            JobEventRepository events,
            LeadImageStore images) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.authorNames = authorNames;
        this.leadService = leadService;
        this.payments = payments;
        this.leads = leads;
        this.taskService = taskService;
        this.plans = plans;
        this.offerings = offerings;
        this.catalogue = catalogue;
        this.sales = sales;
        this.jobs = jobs;
        this.steps = steps;
        this.events = events;
        this.images = images;
    }

    @Transactional(readOnly = true)
    public WorkViews.Board board(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        Map<UUID, List<JobStep>> byJob = steps.findAllByTenantIdOrderByPosition(tenantId).stream()
                .collect(Collectors.groupingBy(JobStep::getJobId));
        Map<UUID, TaskService.Assigned> assigned = assigned(byJob.values().stream()
                .flatMap(List::stream)
                .toList());
        List<TenantMembership> members = memberships.findAllWithUserByTenantId(tenantId);
        Map<UUID, String> names = names(members);
        return new WorkViews.Board(
                jobs.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .map(job -> card(
                                tenantId, job, byJob.getOrDefault(job.getId(), List.of()),
                                assigned, names))
                        .toList(),
                members.stream()
                        .filter(member -> member.getStatus() == TenantMembershipStatus.ACTIVE)
                        .map(member -> new WorkViews.Person(member.getId(), member.getDisplayName()))
                        .sorted(Comparator.comparing(
                                WorkViews.Person::name, String.CASE_INSENSITIVE_ORDER))
                        .toList());
    }

    @Transactional(readOnly = true)
    public WorkViews.Detail detail(UUID userId, UUID tenantId, UUID jobId) {
        TenantRole role = tenantService.requireActiveMembership(userId, tenantId);
        Job job = job(tenantId, jobId);
        List<JobStep> all = steps.findAllByJobIdOrderByPosition(jobId);
        Map<UUID, TaskService.Assigned> assigned = assigned(all);
        Map<UUID, String> names = names(memberships.findAllWithUserByTenantId(tenantId));
        Map<UUID, String> users = authorNames.of(tenantId);
        List<SalesViews.Step> states = JobService.views(all, assigned, names);
        List<WorkViews.Service> services = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            JobStep step = all.get(i);
            services.add(new WorkViews.Service(
                    step.getId(), step.getTitle(), step.getDetails(), step.getType(),
                    states.get(i).state() == SalesViews.StepState.DONE,
                    step.getCompletedAt(),
                    step.getCompletedBy() == null ? null : users.get(step.getCompletedBy())));
        }
        boolean waiting = payments.findAllByLeadId(job.getLeadId()).stream()
                .anyMatch(payment -> payment.getStatus() == PaymentStatus.REPORTED);
        WorkViews.Card card = card(tenantId, job, all, assigned, names);
        return new WorkViews.Detail(
                card,
                job.getBusinessDetails(),
                job.getLanguage() == null
                        ? ClientWorkService.DEFAULT_LANGUAGE
                        : job.getLanguage(),
                images.list(card.phone(), jobId),
                job.getAgreedAmount(),
                job.getPaymentId() == null && job.getTerms() != null
                        && mayHandleMoney(userId, tenantId, job),
                job.getPaymentId() == null && waiting,
                mayHandleMoney(userId, tenantId, job),
                services,
                role == TenantRole.OWNER && job.getPaymentId() != null ? costs(job) : null,
                events.findAllByJobIdOrderByCreatedAtDesc(jobId).stream()
                        .map(event -> new WorkViews.Event(
                                event.getText(),
                                users.get(event.getCreatedBy()),
                                event.getCreatedAt()))
                        .toList());
    }

    @Transactional(readOnly = true)
    public WorkViews.Options options(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return new WorkViews.Options(
                plans.findAllByTenantIdOrderByCreatedAt(tenantId).stream()
                        .map(plan -> {
                            SaleTerms terms = catalogue.terms(tenantId, plan);
                            return new WorkViews.PlanOption(
                                    plan.getId(), terms.planName(), terms.price(),
                                    List.copyOf(plan.getServiceIds()));
                        })
                        .toList(),
                offerings.findAllByTenantIdOrderByName(tenantId).stream()
                        .map(offering -> new WorkViews.ServiceOption(
                                offering.getId(), offering.getName(), offering.getPrice(),
                                offering.isBeforePayment()))
                        .toList());
    }

    /**
     * Makes a card for what the client is interested in: a plan, single services, or both. The
     * amount is what was agreed; left empty it is the sum of the prices.
     */
    public UUID generate(
            UUID userId,
            UUID tenantId,
            UUID leadId,
            UUID planId,
            List<UUID> serviceIds,
            BigDecimal amount,
            String clientDetails) {
        lock(tenantId);
        leadService.requireForWork(userId, tenantId, leadId);
        Job job = jobs.findOpenUnpaid(leadId).orElse(null);
        if (job != null && job.getTerms() != null) {
            throw new ConflictException("This client already has work that is not paid for");
        }
        if (planId == null && serviceIds.isEmpty()) {
            throw new BadRequestException("Choose a plan or a service");
        }
        if (serviceIds.size() > 15 || new HashSet<>(serviceIds).size() != serviceIds.size()) {
            throw new BadRequestException("Choose up to 15 different services");
        }
        BillingPlan plan = planId == null
                ? null
                : plans.findByIdAndTenantId(planId, tenantId)
                        .orElseThrow(() -> new ResourceNotFoundException("Plan not found"));
        SaleTerms base = plan == null ? null : catalogue.terms(tenantId, plan);
        Map<UUID, Offering> byId = offerings.findAllByTenantIdOrderByName(tenantId).stream()
                .collect(Collectors.toMap(Offering::getId, Function.identity()));
        List<SaleTerms.Step> sold = new ArrayList<>(base == null ? List.of() : base.steps());
        BigDecimal price = base == null ? BigDecimal.ZERO : base.price();
        for (UUID serviceId : serviceIds) {
            Offering offering = byId.get(serviceId);
            if (offering == null) {
                throw new ResourceNotFoundException("Service not found");
            }
            // Whatever the plan already delivers is not added, or charged, twice.
            if (plan != null
                    && (offering.isBeforePayment() || plan.getServiceIds().contains(serviceId))) {
                continue;
            }
            sold.add(new SaleTerms.Step(
                    offering.getName(), offering.getInstructions(), offering.getType(),
                    offering.getPrompt(), offering.isBeforePayment()));
            price = price.add(offering.getPrice() == null ? BigDecimal.ZERO : offering.getPrice());
        }
        BigDecimal agreed = amount != null ? amount : price;
        requireAmount(agreed);
        String details = requireDetails(clientDetails);
        SaleTerms terms = new SaleTerms(
                planId,
                base == null ? "Services" : base.planName(),
                null,
                // A price nobody set cannot be what costs are worked out from.
                price.signum() == 0 ? agreed : price,
                catalogue.gstPercent(tenantId),
                base == null ? List.of() : base.costLines(),
                List.copyOf(sold));

        UUID member = memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        if (job == null) {
            job = new Job(tenantId, leadId, terms.planName());
        }
        job.agree(terms, agreed);
        job.describe(details, job.getLanguage());
        job.assignTo(member);
        job = jobs.save(job);
        // Work already started as a sample keeps its steps, and what was made in them.
        List<JobStep> existing = steps.findAllByJobIdOrderByPosition(job.getId());
        int next = existing.size();
        List<SaleTerms.Step> wanted = terms.steps().isEmpty()
                ? List.of(new SaleTerms.Step("Deliver to the client", null, null, null, false))
                : terms.steps();
        for (SaleTerms.Step step : wanted) {
            if (existing.stream().noneMatch(old -> old.getTitle().equals(step.title()))) {
                steps.save(new JobStep(tenantId, job.getId(), next++, step));
            }
        }
        record(job, "Work generated");
        return job.getId();
    }

    /** Work for a client named by phone number, who may not be a lead yet. */
    public UUID generateForPhone(
            UUID userId,
            UUID tenantId,
            String phone,
            UUID planId,
            List<UUID> serviceIds,
            BigDecimal amount,
            String clientDetails) {
        lock(tenantId);
        UUID leadId = leadService.leadForManualWork(userId, tenantId, phone);
        return generate(userId, tenantId, leadId, planId, serviceIds, amount, clientDetails);
    }

    public void saveDetails(UUID userId, UUID tenantId, UUID jobId, String text) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        String details = requireDetails(text);
        if (!details.equals(job.getBusinessDetails())) {
            job.describe(details, job.getLanguage());
            record(job, "Business details changed");
        }
    }

    public void addImage(UUID userId, UUID tenantId, UUID jobId, MultipartFile upload) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        images.add(phone(tenantId, job), jobId, upload);
        record(job, "Image added");
    }

    @Transactional(readOnly = true)
    public FileContent image(UUID userId, UUID tenantId, UUID jobId, String name) {
        tenantService.requireActiveMembership(userId, tenantId);
        return images.read(phone(tenantId, job(tenantId, jobId)), jobId, name);
    }

    public void removeImage(UUID userId, UUID tenantId, UUID jobId, String name) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        images.delete(phone(tenantId, job), jobId, name);
        record(job, "Image removed");
    }

    public void move(UUID userId, UUID tenantId, UUID jobId, JobStatus to) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        JobStatus from = job.getStatus();
        if (from == to) {
            return;
        }
        if (from == JobStatus.CANCELLED && job.getPaymentId() == null
                && jobs.findOpenUnpaid(job.getLeadId()).isPresent()) {
            throw new ConflictException("This client already has other work that is not paid for");
        }
        job.move(to);
        record(job, "Moved from " + from.label() + " to " + to.label());
    }

    public void assign(UUID userId, UUID tenantId, UUID jobId, UUID membershipId) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        if (Objects.equals(job.getAssigneeMembershipId(), membershipId)) {
            return;
        }
        String name = null;
        if (membershipId != null) {
            name = memberships.findAllWithUserByTenantId(tenantId).stream()
                    .filter(member -> member.getId().equals(membershipId)
                            && member.getStatus() == TenantMembershipStatus.ACTIVE)
                    .map(TenantMembership::getDisplayName)
                    .findFirst()
                    .orElseThrow(() -> new BadRequestException("Choose an active team member"));
        }
        job.assignTo(membershipId);
        record(job, name == null ? "Unassigned" : "Assigned to " + name);
    }

    public void setDone(UUID userId, UUID tenantId, UUID jobId, UUID stepId, boolean done) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        JobStep step = steps.findByIdAndTenantId(stepId, tenantId)
                .filter(found -> found.getJobId().equals(jobId))
                .orElseThrow(() -> new ResourceNotFoundException("Service not found"));
        if (done == (step.getCompletedAt() != null)) {
            return;
        }
        if (done) {
            step.complete(userId);
            record(job, "Completed " + step.getTitle());
        } else {
            step.reopen();
            record(job, "Reopened " + step.getTitle());
        }
    }

    /** The money arrived: it is recorded and counted in one go. */
    public void pay(
            UUID userId, UUID tenantId, UUID jobId, BigDecimal amount, String reference) {
        tenantService.requireActiveMembership(userId, tenantId);
        lock(tenantId);
        Job job = job(tenantId, jobId);
        if (!mayHandleMoney(userId, tenantId, job)) {
            throw new ConflictException("Ask the owner or whoever has this work to mark it paid");
        }
        if (job.getPaymentId() != null) {
            throw new ConflictException("This work is already paid for");
        }
        if (job.getTerms() == null) {
            throw new ConflictException("Record this payment on the client's page");
        }
        if (job.getStatus() == JobStatus.CANCELLED) {
            throw new ConflictException("This work was cancelled");
        }
        BigDecimal paid = amount != null ? amount : job.getAgreedAmount();
        requireAmount(paid);
        String how = reference == null ? "" : reference.strip();
        if (how.isEmpty() || how.length() > 100) {
            throw new BadRequestException("Enter the UPI reference, or how the client paid");
        }
        LeadPayment payment = leadService.recordAgreedPayment(
                tenantId, job.getLeadId(), job.getTerms(), paid, how);
        // Delivery sees this card and marks it paid.
        sales.accept(userId, payment);
        record(job, "Marked as paid: ₹" + paid.stripTrailingZeros().toPlainString());
    }

    private void record(Job job, String text) {
        events.save(new JobEvent(job.getTenantId(), job.getId(), text));
    }

    private WorkViews.Card card(
            UUID tenantId,
            Job job,
            List<JobStep> all,
            Map<UUID, TaskService.Assigned> assigned,
            Map<UUID, String> names) {
        LeadService.WorkLead client = leadService.clientOf(tenantId, job.getLeadId());
        int done = (int) JobService.views(all, assigned, names).stream()
                .filter(view -> view.state() == SalesViews.StepState.DONE)
                .count();
        return new WorkViews.Card(
                job.getId(),
                job.getLeadId(),
                job.getTitle(),
                client.name(),
                client.phone(),
                job.getStatus(),
                job.getAssigneeMembershipId(),
                job.getAssigneeMembershipId() == null
                        ? null
                        : names.get(job.getAssigneeMembershipId()),
                done,
                all.size(),
                job.getPaymentId() != null,
                job.getTerms() != null);
    }

    private List<SalesViews.Cost> costs(Job job) {
        SaleTerms terms = payments.findById(job.getPaymentId()).orElseThrow().getTerms();
        List<SalesViews.Cost> costs = new ArrayList<>();
        for (int i = 0; terms != null && i < terms.costLines().size(); i++) {
            SaleTerms.CostLine line = terms.costLines().get(i);
            if (!line.incentive()) {
                costs.add(new SalesViews.Cost(
                        i, line.name(), line.of(terms.price()), job.getActualCosts().get(i)));
            }
        }
        return costs;
    }

    private Map<UUID, TaskService.Assigned> assigned(List<JobStep> all) {
        return taskService.assigned(
                all.stream().map(JobStep::getTaskId).filter(Objects::nonNull).toList());
    }

    private boolean mayOpenClient(UUID userId, UUID tenantId, UUID leadId) {
        if (tenantService.requireActiveMembership(userId, tenantId) == TenantRole.OWNER) {
            return true;
        }
        UUID member = memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        return leads.findByIdAndTenantId(leadId, tenantId)
                .filter(lead -> member.equals(lead.getAssignedMembershipId()))
                .isPresent();
    }

    private boolean mayHandleMoney(UUID userId, UUID tenantId, Job job) {
        UUID member = memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        return member.equals(job.getAssigneeMembershipId())
                || mayOpenClient(userId, tenantId, job.getLeadId());
    }

    private static Map<UUID, String> names(List<TenantMembership> members) {
        return members.stream()
                .collect(Collectors.toMap(TenantMembership::getId, TenantMembership::getDisplayName));
    }

    private String phone(UUID tenantId, Job job) {
        return leadService.clientOf(tenantId, job.getLeadId()).phone();
    }

    private static String requireDetails(String text) {
        String details = text == null ? "" : text.strip();
        if (details.isEmpty() || details.length() > 4000) {
            throw new BadRequestException("Enter the client details, up to 4000 characters");
        }
        return details;
    }

    private static void requireAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ONE) < 0 || amount.scale() > 2
                || amount.precision() - amount.scale() > 8) {
            throw new BadRequestException("Enter the agreed price");
        }
    }

    private Job job(UUID tenantId, UUID jobId) {
        return jobs.findById(jobId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .orElseThrow(() -> new ResourceNotFoundException("Work not found"));
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
