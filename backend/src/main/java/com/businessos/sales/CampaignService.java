package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.lead.LeadPaymentRepository;
import com.businessos.lead.LeadService;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import com.businessos.task.TaskService;
import com.businessos.tenant.Permission;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Running a sold ad campaign. Whoever was given it, and whoever hands out work, may see it.
 */
@Service
@Profile("!test")
@Transactional
public class CampaignService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final TaskService taskService;
    private final LeadService leadService;
    private final CustomerAuthorNames authorNames;
    private final LeadPaymentRepository payments;
    private final JobRepository jobs;
    private final JobStepRepository steps;
    private final StepVersionRepository versions;
    private final CampaignUpdateRepository updates;

    public CampaignService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            TaskService taskService,
            LeadService leadService,
            CustomerAuthorNames authorNames,
            LeadPaymentRepository payments,
            JobRepository jobs,
            JobStepRepository steps,
            StepVersionRepository versions,
            CampaignUpdateRepository updates) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.taskService = taskService;
        this.leadService = leadService;
        this.authorNames = authorNames;
        this.payments = payments;
        this.jobs = jobs;
        this.steps = steps;
        this.versions = versions;
        this.updates = updates;
    }

    /** Who is asking. */
    private record Viewer(UUID membershipId, boolean owner, boolean assigns) {}

    /** A campaign step with what is needed to decide who may do what with it. */
    private record Found(
            Job job, JobStep step, List<JobStep> all, SalesViews.Step view, UUID assignee) {}

    /** Every campaign that is ready or under way, for whoever hands out work. */
    @Transactional(readOnly = true)
    public List<CampaignViews.Row> all(UUID userId, UUID tenantId) {
        tenantService.requirePermission(userId, tenantId, Permission.TASKS_ASSIGN);
        Viewer viewer = viewer(userId, tenantId);
        return found(tenantId).stream()
                .filter(each -> each.view().state() != SalesViews.StepState.LOCKED
                        || each.assignee() != null)
                .map(each -> row(tenantId, viewer, each, entries(each.step().getId())))
                .toList();
    }

    /** The unfinished campaigns given to this person. */
    @Transactional(readOnly = true)
    public List<CampaignViews.Row> mine(UUID userId, UUID tenantId) {
        Viewer viewer = viewer(userId, tenantId);
        return found(tenantId).stream()
                .filter(each -> viewer.membershipId().equals(each.assignee())
                        && each.view().state() != SalesViews.StepState.DONE)
                .map(each -> row(tenantId, viewer, each, entries(each.step().getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public CampaignViews.Campaign view(UUID userId, UUID tenantId, UUID stepId) {
        Viewer viewer = viewer(userId, tenantId);
        Found found = require(tenantId, viewer, stepId);
        List<CampaignUpdate> entries = entries(stepId);
        Map<UUID, String> names = authorNames.of(tenantId);
        return new CampaignViews.Campaign(
                row(tenantId, viewer, found, entries),
                found.step().getDetails(),
                mayUpdate(viewer, found),
                materials(found.all()),
                entries.reversed().stream()
                        .map(entry -> new CampaignViews.Entry(
                                entry.getStatus(), entry.getSpent(), entry.getResults(),
                                entry.getFeedback(), entry.getCreatedAt(),
                                names.get(entry.getCreatedBy())))
                        .toList());
    }

    /** Completed finishes the step; any other status leaves it, or puts it back, under way. */
    public void record(
            UUID userId,
            UUID tenantId,
            UUID stepId,
            CampaignStatus status,
            BigDecimal spent,
            String results,
            String feedback) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        Viewer viewer = viewer(userId, tenantId);
        Found found = require(tenantId, viewer, stepId);
        if (!mayUpdate(viewer, found)) {
            throw new ConflictException("Only the person this work is assigned to can update it");
        }
        if (spent != null && (spent.signum() < 0 || spent.scale() > 2
                || spent.precision() - spent.scale() > 8)) {
            throw new BadRequestException("Check the amount spent");
        }
        updates.save(new CampaignUpdate(
                tenantId, stepId, status, spent, optional(results), optional(feedback)));
        if (status == CampaignStatus.COMPLETED) {
            found.step().complete(userId);
            countSpend(found.job(), spent != null ? spent : latestSpent(entries(stepId)));
        } else {
            found.step().reopen();
        }
    }

    /** The money report uses what was really spent, unless the owner has already entered it. */
    private void countSpend(Job job, BigDecimal spent) {
        SaleTerms terms = terms(job);
        for (int i = 0; spent != null && terms != null && i < terms.costLines().size(); i++) {
            SaleTerms.CostLine line = terms.costLines().get(i);
            if (line.adBudget() && !line.incentive()) {
                Map<Integer, BigDecimal> actual = new HashMap<>(job.getActualCosts());
                actual.putIfAbsent(i, spent);
                job.spent(actual);
                return;
            }
        }
    }

    /** What was sold: from the payment once there is one, else what was agreed. */
    private SaleTerms terms(Job job) {
        return job.getPaymentId() == null
                ? job.getTerms()
                : payments.findById(job.getPaymentId()).orElseThrow().getTerms();
    }

    private Viewer viewer(UUID userId, UUID tenantId) {
        TenantRole role = tenantService.requireActiveMembership(userId, tenantId);
        TenantMembership member =
                memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow();
        boolean assigns;
        try {
            tenantService.requirePermission(userId, tenantId, Permission.TASKS_ASSIGN);
            assigns = true;
        } catch (RuntimeException exception) {
            assigns = false;
        }
        return new Viewer(member.getId(), role == TenantRole.OWNER, assigns);
    }

    /** The campaign steps of paid or generated work, newest work first. */
    private List<Found> found(UUID tenantId) {
        Map<UUID, List<JobStep>> byJob = steps.findAllByTenantIdOrderByPosition(tenantId).stream()
                .collect(Collectors.groupingBy(JobStep::getJobId));
        Map<UUID, TaskService.Assigned> assigned = taskService.assigned(byJob.values().stream()
                .flatMap(List::stream)
                .map(JobStep::getTaskId)
                .filter(Objects::nonNull)
                .toList());
        Map<UUID, String> names = memberships.findAllWithUserByTenantId(tenantId).stream()
                .collect(Collectors.toMap(TenantMembership::getId, TenantMembership::getDisplayName));
        return jobs.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .filter(job -> job.getStatus() != JobStatus.CANCELLED
                        && (job.getPaymentId() != null || job.getTerms() != null))
                .flatMap(job -> {
                    List<JobStep> all = byJob.getOrDefault(job.getId(), List.of());
                    Map<UUID, SalesViews.Step> views = JobService.views(all, assigned, names)
                            .stream()
                            .collect(Collectors.toMap(SalesViews.Step::id, view -> view));
                    return all.stream()
                            .filter(step -> step.getType() == ServiceType.AD_CAMPAIGN)
                            .map(step -> {
                                TaskService.Assigned task = step.getTaskId() == null
                                        ? null
                                        : assigned.get(step.getTaskId());
                                SalesViews.Step view = views.get(step.getId());
                                // Without a day's task, it belongs to whoever has the card.
                                return new Found(job, step, all, view,
                                        task == null || view.assignee() == null
                                                ? job.getAssigneeMembershipId()
                                                : task.membershipId());
                            });
                })
                .toList();
    }

    private Found require(UUID tenantId, Viewer viewer, UUID stepId) {
        return found(tenantId).stream()
                .filter(each -> each.step().getId().equals(stepId)
                        && (viewer.assigns() || viewer.membershipId().equals(each.assignee())))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Campaign not found"));
    }

    private static boolean mayUpdate(Viewer viewer, Found found) {
        return found.assignee() != null
                && (viewer.owner() || viewer.membershipId().equals(found.assignee()));
    }

    private List<CampaignUpdate> entries(UUID stepId) {
        return updates.findAllByStepIdInOrderByCreatedAt(List.of(stepId));
    }

    private static BigDecimal latestSpent(List<CampaignUpdate> entries) {
        return entries.reversed().stream()
                .map(CampaignUpdate::getSpent)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private CampaignViews.Row row(
            UUID tenantId, Viewer viewer, Found found, List<CampaignUpdate> entries) {
        SaleTerms sold = terms(found.job());
        LeadService.WorkLead client = leadService.clientOf(tenantId, found.job().getLeadId());
        // A cost the owner hid stays hidden from everyone else.
        BigDecimal budget = sold == null
                ? null
                : sold.costLines().stream()
                        .filter(line -> line.adBudget() && (viewer.owner() || line.visible()))
                        .map(line -> line.of(sold.price()))
                        .reduce(BigDecimal::add)
                        .orElse(null);
        CampaignUpdate latest = entries.isEmpty() ? null : entries.get(entries.size() - 1);
        return new CampaignViews.Row(
                found.step().getId(),
                found.step().getTitle(),
                found.job().getTitle(),
                client.name(),
                client.phone(),
                budget,
                found.view().assignee(),
                found.view().date(),
                latest == null ? null : latest.getStatus(),
                latestSpent(entries),
                latest == null ? null : latest.getCreatedAt());
    }

    /** The newest of everything made for the client; for words, the one they approved. */
    private List<CampaignViews.Material> materials(List<JobStep> all) {
        Map<UUID, List<StepVersion>> byStep = versions
                .findAllByStepIdInOrderByNumber(all.stream().map(JobStep::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(StepVersion::getStepId));
        return all.stream()
                .filter(step -> byStep.containsKey(step.getId()))
                .map(step -> {
                    List<StepVersion> made = byStep.get(step.getId());
                    StepVersion chosen = made.stream()
                            .filter(version -> version.getApprovedAt() != null)
                            .findFirst()
                            .orElse(made.get(made.size() - 1));
                    return new CampaignViews.Material(
                            step.getTitle(), step.getType(), chosen.getContent(),
                            chosen.getFileName(), chosen.getFileSize());
                })
                .toList();
    }

    private static String optional(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String clean = text.strip();
        if (clean.length() > 2000) {
            throw new BadRequestException("Keep results and feedback under 2000 characters");
        }
        return clean;
    }
}
