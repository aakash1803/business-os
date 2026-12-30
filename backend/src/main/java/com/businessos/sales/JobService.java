package com.businessos.sales;

import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.lead.Lead;
import com.businessos.lead.LeadPayment;
import com.businessos.lead.LeadPaymentRepository;
import com.businessos.lead.LeadRepository;
import com.businessos.task.TaskService;
import com.businessos.task.TaskStatus;
import com.businessos.tenant.Permission;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.businessos.common.BadRequestException;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import com.businessos.tenant.TenantRole;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The delivery work of confirmed sales. A step opens when the one before it is done. */
@Service
@Profile("!test")
@Transactional
public class JobService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final TaskService taskService;
    private final LeadRepository leads;
    private final LeadPaymentRepository payments;
    private final JobRepository jobs;
    private final JobStepRepository steps;

    public JobService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            TaskService taskService,
            LeadRepository leads,
            LeadPaymentRepository payments,
            JobRepository jobs,
            JobStepRepository steps) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.taskService = taskService;
        this.leads = leads;
        this.payments = payments;
        this.jobs = jobs;
        this.steps = steps;
    }

    /** Unfinished jobs first, newest first within each. */
    @Transactional(readOnly = true)
    public List<SalesViews.Job> jobs(UUID userId, UUID tenantId) {
        requireAssign(userId, tenantId);
        // Spend and costs are the owner's business only.
        boolean owner =
                tenantService.requireActiveMembership(userId, tenantId) == TenantRole.OWNER;
        Map<UUID, List<JobStep>> byJob = steps.findAllByTenantIdOrderByPosition(tenantId).stream()
                .collect(Collectors.groupingBy(JobStep::getJobId));
        Map<UUID, TaskService.Assigned> assigned = taskService.assigned(byJob.values().stream()
                .flatMap(List::stream)
                .map(JobStep::getTaskId)
                .filter(Objects::nonNull)
                .toList());
        Map<UUID, String> names = memberships.findAllWithUserByTenantId(tenantId).stream()
                .collect(Collectors.toMap(TenantMembership::getId, TenantMembership::getDisplayName));
        // Samples are not delivery work until they are paid for.
        List<Job> all = jobs.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .filter(job -> job.getPaymentId() != null)
                .toList();
        Map<UUID, LeadPayment> paid = payments
                .findAllById(all.stream().map(Job::getPaymentId).toList())
                .stream()
                .collect(Collectors.toMap(LeadPayment::getId, Function.identity()));
        Map<UUID, String> phones = leads
                .findAllById(paid.values().stream().map(LeadPayment::getLeadId).toList())
                .stream()
                .collect(Collectors.toMap(Lead::getId, Lead::getPhone));
        return all.stream()
                .map(job -> {
                    List<SalesViews.Step> views =
                            views(byJob.getOrDefault(job.getId(), List.of()), assigned, names);
                    boolean done = views.stream()
                            .allMatch(step -> step.state() == SalesViews.StepState.DONE);
                    return new SalesViews.Job(
                            job.getId(),
                            job.getTitle(),
                            phones.get(paid.get(job.getPaymentId()).getLeadId()),
                            job.getLeadId(),
                            done,
                            views,
                            owner ? costs(job, paid.get(job.getPaymentId())) : null);
                })
                .sorted(Comparator.comparing(SalesViews.Job::done))
                .toList();
    }

    /** Replaces what a job actually cost, line by line. A missing line counts as planned. */
    public void recordSpend(
            UUID userId, UUID tenantId, UUID jobId, Map<Integer, BigDecimal> actual) {
        tenantService.requireActiveMembershipWithRoles(
                userId, tenantId, EnumSet.of(TenantRole.OWNER));
        Job job = jobs.findById(jobId)
                .filter(candidate -> candidate.getTenantId().equals(tenantId)
                        && candidate.getPaymentId() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found"));
        Set<Integer> lines = costs(job, payments.findById(job.getPaymentId()).orElseThrow())
                .stream()
                .map(SalesViews.Cost::line)
                .collect(Collectors.toSet());
        actual.forEach((line, amount) -> {
            if (!lines.contains(line) || amount == null || amount.signum() < 0
                    || amount.scale() > 2 || amount.precision() - amount.scale() > 8) {
                throw new BadRequestException("Check the amount spent");
            }
        });
        job.spent(new HashMap<>(actual));
    }

    private static List<SalesViews.Cost> costs(Job job, LeadPayment payment) {
        SaleTerms terms = payment.getTerms();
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

    public void assign(
            UUID userId, UUID tenantId, UUID stepId, UUID membershipId, LocalDate date) {
        requireAssign(userId, tenantId);
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        JobStep step = steps.findByIdAndTenantId(stepId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Step not found"));
        List<JobStep> all = steps.findAllByJobIdOrderByPosition(step.getJobId());
        Map<UUID, TaskService.Assigned> assigned = taskService.assigned(
                all.stream().map(JobStep::getTaskId).filter(Objects::nonNull).toList());
        SalesViews.StepState state = views(all, assigned, Map.of()).stream()
                .filter(view -> view.id().equals(stepId))
                .findFirst()
                .orElseThrow()
                .state();
        if (state != SalesViews.StepState.WAITING) {
            throw new ConflictException(switch (state) {
                case LOCKED -> "Finish the step before this one first";
                case SELLER -> "The seller does this step on the client's page";
                default -> "This step is already given out";
            });
        }
        Job job = jobs.findById(step.getJobId()).orElseThrow();
        if (job.getPaymentId() == null) {
            throw new ConflictException("This client has not paid yet");
        }
        LeadPayment payment = payments.findById(job.getPaymentId()).orElseThrow();
        String phone = leads.findById(payment.getLeadId()).orElseThrow().getPhone();
        // Only what the owner left visible goes into the task.
        StringBuilder details = new StringBuilder("Client: ").append(phone);
        if (step.getDetails() != null) {
            details.append('\n').append(step.getDetails());
        }
        if (payment.getTerms() != null) {
            SalesService.visibleCosts(payment.getTerms()).forEach(line -> details
                    .append('\n').append(line.name()).append(": ₹")
                    .append(line.amount().stripTrailingZeros().toPlainString()));
        }
        step.giveAs(taskService.createForJob(
                userId, tenantId, membershipId, date,
                step.getTitle() + " - " + job.getTitle(), details.toString()));
    }

    static List<SalesViews.Step> views(
            List<JobStep> ordered,
            Map<UUID, TaskService.Assigned> assigned,
            Map<UUID, String> names) {
        List<SalesViews.Step> views = new ArrayList<>();
        boolean open = true;
        for (JobStep step : ordered) {
            TaskService.Assigned task =
                    step.getTaskId() == null ? null : assigned.get(step.getTaskId());
            boolean live = task != null && task.status() != TaskStatus.CANCELLED;
            SalesViews.StepState state;
            // A campaign is finished when it is recorded as completed, not when a day's task is.
            boolean campaign = step.getType() == ServiceType.AD_CAMPAIGN;
            if (step.getCompletedAt() != null
                    || (!campaign && live && task.status() == TaskStatus.DONE)) {
                state = SalesViews.StepState.DONE;
            } else if (live) {
                state = SalesViews.StepState.ASSIGNED;
            } else if (step.madeBySeller()) {
                state = SalesViews.StepState.SELLER;
            } else {
                state = open ? SalesViews.StepState.WAITING : SalesViews.StepState.LOCKED;
            }
            views.add(new SalesViews.Step(
                    step.getId(), step.getTitle(), step.getDetails(), state,
                    live ? names.get(task.membershipId()) : null,
                    live ? task.date() : null,
                    step.getType()));
            open = open && state == SalesViews.StepState.DONE;
        }
        return views;
    }

    private void requireAssign(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.TASKS_ASSIGN);
    }
}
