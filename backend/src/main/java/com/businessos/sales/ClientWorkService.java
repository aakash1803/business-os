package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.lead.LeadService;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import com.businessos.lead.StatusCategory;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the seller makes for a lead: samples before payment, the rest of the content after it.
 * Whoever may work the lead may do this.
 */
@Service
@Profile("!test")
@Transactional
public class ClientWorkService {

    private static final String DEFAULT_LANGUAGE = "Gujarati";

    private final LeadService leadService;
    private final TenantRepository tenantRepository;
    private final CustomerAuthorNames authorNames;
    private final OfferingRepository offerings;
    private final JobRepository jobs;
    private final JobStepRepository steps;
    private final StepVersionRepository versions;
    private final JobEventRepository events;
    private final TenantService tenantService;
    private final TenantMembershipRepository memberships;

    public ClientWorkService(
            LeadService leadService,
            TenantRepository tenantRepository,
            CustomerAuthorNames authorNames,
            OfferingRepository offerings,
            JobRepository jobs,
            JobStepRepository steps,
            StepVersionRepository versions,
            JobEventRepository events,
            TenantService tenantService,
            TenantMembershipRepository memberships) {
        this.leadService = leadService;
        this.tenantRepository = tenantRepository;
        this.authorNames = authorNames;
        this.offerings = offerings;
        this.jobs = jobs;
        this.steps = steps;
        this.versions = versions;
        this.events = events;
        this.tenantService = tenantService;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public ClientWorkViews.Work view(UUID userId, UUID tenantId, UUID leadId) {
        LeadService.WorkLead lead = client(userId, tenantId, leadId);
        Job job = current(tenantId, leadId);
        boolean open = lead.category() == StatusCategory.OPEN;
        LeadService.PaymentState payment = leadService.latestPayment(leadId).orElse(null);
        if (job == null) {
            return new ClientWorkViews.Work(
                    leadId, lead.name(), lead.phone(), false, open, false, null,
                    DEFAULT_LANGUAGE, List.of(), open, payment);
        }
        List<JobStep> all = steps.findAllByJobIdOrderByPosition(job.getId());
        Map<UUID, List<StepVersion>> byStep = versions
                .findAllByStepIdInOrderByNumber(all.stream().map(JobStep::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(StepVersion::getStepId));
        Map<UUID, String> names = authorNames.of(tenantId);
        boolean paid = job.getPaymentId() != null;
        // Generated work is paid for on its card.
        boolean canPay = open && (paid || job.getTerms() == null);
        return new ClientWorkViews.Work(
                leadId,
                lead.name(),
                lead.phone(),
                true,
                paid && open,
                paid,
                job.getBusinessDetails(),
                job.getLanguage() == null ? DEFAULT_LANGUAGE : job.getLanguage(),
                all.stream()
                        .map(step -> new ClientWorkViews.Step(
                                step.getId(),
                                step.getTitle(),
                                step.getDetails(),
                                step.getType(),
                                step.getPrompt(),
                                editable(job, step, all),
                                step.getCompletedAt(),
                                step.getCompletedBy() == null
                                        ? null
                                        : names.get(step.getCompletedBy()),
                                byStep.getOrDefault(step.getId(), List.of()).stream()
                                        .map(version -> new ClientWorkViews.Version(
                                                version.getId(),
                                                version.getNumber(),
                                                version.getContent(),
                                                version.getFileName(),
                                                version.getFileSize(),
                                                version.getCreatedAt(),
                                                names.get(version.getCreatedBy()),
                                                version.getApprovedAt() != null))
                                        .toList()))
                        .toList(),
                canPay,
                payment);
    }

    /** Starting twice changes nothing. */
    public void start(UUID userId, UUID tenantId, UUID leadId) {
        lock(tenantId);
        LeadService.WorkLead lead = leadService.requireForWork(userId, tenantId, leadId);
        if (jobs.findOpenUnpaid(leadId).isPresent()) {
            return;
        }
        if (lead.category() != StatusCategory.OPEN) {
            throw new ConflictException("Work can only be started for an open lead");
        }
        List<Offering> samples = offerings.findAllByTenantIdOrderByName(tenantId).stream()
                .filter(Offering::isBeforePayment)
                .sorted(Comparator.comparing(Offering::getType))
                .toList();
        if (samples.isEmpty()) {
            throw new ConflictException(
                    "Ask the owner to add a service that is done before payment");
        }
        Job job = jobs.save(new Job(tenantId, leadId, "Sample"));
        int position = 0;
        for (Offering sample : samples) {
            steps.save(new JobStep(tenantId, job.getId(), position++, new SaleTerms.Step(
                    sample.getName(), sample.getInstructions(), sample.getType(),
                    sample.getPrompt(), true)));
        }
    }

    public void describe(
            UUID userId, UUID tenantId, UUID leadId, String details, String language) {
        lock(tenantId);
        client(userId, tenantId, leadId);
        Job job = jobs.findOpenUnpaid(leadId)
                .orElseThrow(() -> new ConflictException("Start the work first"));
        job.describe(
                optional(details, 4000, "business details"), optional(language, 40, "a language"));
    }

    /** Text, or a link, for text and website steps; otherwise the name of a saved file. */
    public void addVersion(
            UUID userId,
            UUID tenantId,
            UUID stepId,
            String content,
            String fileName,
            Long fileSize) {
        JobStep step = editable(userId, tenantId, stepId);
        boolean written =
                step.getType() == ServiceType.TEXT || step.getType() == ServiceType.WEBSITE;
        String text = written ? optional(content, 10000, "the text") : null;
        String file = written ? null : optional(fileName, 500, "a file name");
        if (written ? text == null : file == null || fileSize == null || fileSize < 0) {
            throw new BadRequestException(written ? "Paste the text first" : "Choose a file");
        }
        List<StepVersion> earlier = versions.findAllByStepIdInOrderByNumber(List.of(stepId));
        int number = earlier.isEmpty() ? 1 : earlier.get(earlier.size() - 1).getNumber() + 1;
        versions.save(new StepVersion(
                tenantId, stepId, number, text, file, written ? null : fileSize));
        // New words have not been approved yet.
        if (step.getType() == ServiceType.TEXT) {
            step.reopen();
        }
    }

    /** The client agreed to this text, which finishes the step. */
    public void approve(UUID userId, UUID tenantId, UUID stepId, UUID versionId) {
        JobStep step = editable(userId, tenantId, stepId);
        if (step.getType() != ServiceType.TEXT) {
            throw new BadRequestException("Only text is approved; mark this step done instead");
        }
        List<StepVersion> all = versions.findAllByStepIdInOrderByNumber(List.of(stepId));
        StepVersion chosen = all.stream()
                .filter(version -> version.getId().equals(versionId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Version not found"));
        all.forEach(StepVersion::withdrawApproval);
        chosen.approve(userId);
        finish(userId, step);
    }

    public void done(UUID userId, UUID tenantId, UUID stepId) {
        JobStep step = editable(userId, tenantId, stepId);
        if (step.getType() == ServiceType.TEXT) {
            throw new BadRequestException("Text is finished when the client approves it");
        }
        finish(userId, step);
    }

    private void finish(UUID userId, JobStep step) {
        if (step.getCompletedAt() == null) {
            events.save(new JobEvent(
                    step.getTenantId(), step.getJobId(), "Completed " + step.getTitle()));
        }
        step.complete(userId);
    }

    /** Work on the leads assigned to this person that still needs them. */
    @Transactional(readOnly = true)
    public List<ClientWorkViews.Mine> mine(UUID userId, UUID tenantId) {
        Map<UUID, List<JobStep>> byJob = steps.findAllByTenantIdOrderByPosition(tenantId).stream()
                .collect(Collectors.groupingBy(JobStep::getJobId));
        // Newest first, so a lead with two jobs shows the newer one.
        Map<UUID, Job> open = jobs.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .filter(job -> job.getStatus() != JobStatus.CANCELLED)
                .filter(job -> (job.getPaymentId() == null && job.getTerms() == null)
                        || byJob.getOrDefault(job.getId(), List.of()).stream()
                                .anyMatch(step -> step.getCompletedAt() == null
                                        && step.getTaskId() == null
                                        && step.madeBySeller()))
                .collect(Collectors.toMap(Job::getLeadId, job -> job, (newer, older) -> newer));
        return leadService.assignedTo(userId, tenantId, open.keySet()).stream()
                .map(lead -> {
                    Job job = open.get(lead.id());
                    boolean paid = job.getPaymentId() != null;
                    List<JobStep> theirs = byJob.getOrDefault(job.getId(), List.of()).stream()
                            .filter(step -> paid || job.getTerms() != null
                                    ? step.madeBySeller()
                                    : step.isBeforePayment())
                            .toList();
                    int done = (int) theirs.stream()
                            .filter(step -> step.getCompletedAt() != null)
                            .count();
                    return new ClientWorkViews.Mine(
                            lead.id(), lead.name(), lead.phone(), paid, done, theirs.size());
                })
                .sorted(Comparator.comparing(ClientWorkViews.Mine::name))
                .toList();
    }

    private static boolean editable(Job job, JobStep step, List<JobStep> all) {
        // Generated work never waits for payment.
        if (job.getPaymentId() == null && job.getTerms() == null) {
            return step.isBeforePayment();
        }
        // What the client approved before paying stays as it was, and once a campaign is
        // under way the content it uses is no longer changed.
        return step.madeBySeller()
                && step.getTaskId() == null
                && !(step.isBeforePayment() && step.getCompletedAt() != null)
                && all.stream().noneMatch(other -> other.getType() == ServiceType.AD_CAMPAIGN
                        && other.getTaskId() != null);
    }

    private Job current(UUID tenantId, UUID leadId) {
        return jobs.findOpenUnpaid(leadId)
                .or(() -> jobs.findFirstByTenantIdAndLeadIdOrderByCreatedAtDesc(tenantId, leadId))
                .orElse(null);
    }

    private JobStep editable(UUID userId, UUID tenantId, UUID stepId) {
        lock(tenantId);
        JobStep step = steps.findByIdAndTenantId(stepId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Step not found"));
        Job job = jobs.findById(step.getJobId()).orElseThrow();
        client(userId, tenantId, job.getLeadId());
        if (!editable(job, step, steps.findAllByJobIdOrderByPosition(job.getId()))) {
            throw new ConflictException("This step can no longer be changed here");
        }
        return step;
    }

    /** Whoever has the lead, the owner, or whoever a card for this client is assigned to. */
    private LeadService.WorkLead client(UUID userId, UUID tenantId, UUID leadId) {
        tenantService.requireActiveMembership(userId, tenantId);
        UUID member = memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        boolean onCard = jobs.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .anyMatch(job -> job.getLeadId().equals(leadId)
                        && job.getStatus() != JobStatus.CANCELLED
                        && member.equals(job.getAssigneeMembershipId()));
        return onCard
                ? leadService.clientOf(tenantId, leadId)
                : leadService.requireForWork(userId, tenantId, leadId);
    }

    private static String optional(String text, int max, String what) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String clean = text.strip();
        if (clean.length() > max) {
            throw new BadRequestException("Enter " + what + " of up to " + max + " characters");
        }
        return clean;
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
