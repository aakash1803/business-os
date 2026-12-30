package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.lead.Lead;
import com.businessos.lead.LeadPayment;
import com.businessos.lead.LeadPaymentRepository;
import com.businessos.lead.LeadRepository;
import com.businessos.lead.LeadService;
import com.businessos.lead.PaymentStatus;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import com.businessos.paypage.BillingPlan;
import com.businessos.paypage.BillingPlanRepository;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Services and plan breakdowns, and the owner confirming what was sold. */
@Service
@Profile("!test")
@Transactional
public class SalesService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final CustomerAuthorNames authorNames;
    private final LeadRepository leads;
    private final LeadPaymentRepository payments;
    private final LeadService leadService;
    private final BillingPlanRepository plans;
    private final PlanCatalogue catalogue;
    private final OfferingRepository offerings;
    private final MoneySettingsRepository settings;
    private final JobRepository jobs;
    private final JobStepRepository steps;
    private final IncentiveRepository incentives;

    public SalesService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            CustomerAuthorNames authorNames,
            LeadRepository leads,
            LeadPaymentRepository payments,
            LeadService leadService,
            BillingPlanRepository plans,
            PlanCatalogue catalogue,
            OfferingRepository offerings,
            MoneySettingsRepository settings,
            JobRepository jobs,
            JobStepRepository steps,
            IncentiveRepository incentives) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.authorNames = authorNames;
        this.leads = leads;
        this.payments = payments;
        this.leadService = leadService;
        this.plans = plans;
        this.catalogue = catalogue;
        this.offerings = offerings;
        this.settings = settings;
        this.jobs = jobs;
        this.steps = steps;
        this.incentives = incentives;
    }

    @Transactional(readOnly = true)
    public SalesViews.Setup setup(UUID userId, UUID tenantId) {
        requireOwner(userId, tenantId);
        return new SalesViews.Setup(
                catalogue.gstPercent(tenantId),
                offerings.findAllByTenantIdOrderByName(tenantId).stream()
                        .map(offering -> new SalesViews.Service(
                                offering.getId(),
                                offering.getName(),
                                offering.getType(),
                                offering.getPrompt(),
                                offering.getInstructions(),
                                offering.isBeforePayment()))
                        .toList(),
                plans.findAllByTenantIdOrderByCreatedAt(tenantId).stream()
                        .map(plan -> new SalesViews.Plan(
                                plan.getId(), plan.getName(), plan.getAmount(),
                                List.copyOf(plan.getServiceIds()), plan.getCostLines()))
                        .toList());
    }

    public void setGst(UUID userId, UUID tenantId, BigDecimal percent) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        if (percent == null || percent.signum() < 0 || percent.compareTo(BigDecimal.valueOf(50)) > 0
                || percent.scale() > 2) {
            throw new BadRequestException("Enter a GST rate from 0 to 50");
        }
        MoneySettings row = settings.findByTenantId(tenantId)
                .orElseGet(() -> new MoneySettings(tenantId));
        row.setGstPercent(percent);
        settings.save(row);
    }

    /** {@code serviceId} is null for a new service. */
    public void saveService(
            UUID userId, UUID tenantId, UUID serviceId, SalesController.ServiceRequest wanted) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        String name = requireText(wanted.name(), 100, "a name");
        boolean taken = offerings.findAllByTenantIdOrderByName(tenantId).stream()
                .anyMatch(other -> !other.getId().equals(serviceId)
                        && other.getName().equalsIgnoreCase(name));
        if (taken) {
            throw new ConflictException("There is already a service with this name");
        }
        if (wanted.beforePayment() && wanted.type() == ServiceType.AD_CAMPAIGN) {
            throw new BadRequestException("An ad campaign can only run after payment");
        }
        // Every plan already gets a sample service, so none of them may list it as well.
        if (serviceId != null && wanted.beforePayment()
                && plans.existsByTenantIdAndServiceIdsContaining(tenantId, serviceId)) {
            throw new ConflictException("Remove this service from its plans first");
        }
        Offering offering = serviceId == null ? new Offering(tenantId) : offering(tenantId, serviceId);
        offering.change(
                name,
                wanted.type(),
                optionalText(wanted.prompt(), 4000, "a prompt"),
                optionalText(wanted.instructions(), 1000, "instructions"),
                wanted.beforePayment());
        offerings.save(offering);
    }

    /** Sales already made keep their own copy of what they bought. */
    public void deleteService(UUID userId, UUID tenantId, UUID serviceId) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        Offering offering = offering(tenantId, serviceId);
        if (plans.existsByTenantIdAndServiceIdsContaining(tenantId, serviceId)) {
            throw new ConflictException("Remove this service from its plans first");
        }
        offerings.delete(offering);
    }

    /** What a plan delivers after payment, and where its price goes. */
    public void saveBreakdown(
            UUID userId,
            UUID tenantId,
            UUID planId,
            List<UUID> serviceIds,
            List<SaleTerms.CostLine> lines) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        BillingPlan plan = plans.findByIdAndTenantId(planId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Plan not found"));
        if (serviceIds.size() > 15 || new HashSet<>(serviceIds).size() != serviceIds.size()) {
            throw new BadRequestException("Choose up to 15 different services");
        }
        for (UUID serviceId : serviceIds) {
            if (offering(tenantId, serviceId).isBeforePayment()) {
                throw new BadRequestException("Services done before payment are in every plan");
            }
        }
        if (lines.size() > 10) {
            throw new BadRequestException("Use at most 10 cost lines");
        }
        if (lines.stream().filter(SaleTerms.CostLine::incentive).count() > 1
                || lines.stream().filter(SaleTerms.CostLine::adBudget).count() > 1
                || lines.stream().anyMatch(line -> line.incentive() && line.adBudget())) {
            throw new BadRequestException(
                    "Mark one line as the incentive and a different one as the ad budget");
        }
        plan.sellAs(serviceIds, lines.stream()
                .map(line -> {
                    BigDecimal value = line.value();
                    if (line.kind() == null || value == null || value.signum() < 0
                            || value.scale() > 2 || value.precision() - value.scale() > 8
                            || (line.kind() == SaleTerms.CostKind.PERCENT
                                    && value.compareTo(BigDecimal.valueOf(100)) > 0)) {
                        throw new BadRequestException("Check the value of each cost line");
                    }
                    return new SaleTerms.CostLine(
                            requireText(line.name(), 100, "a name for each cost line"),
                            line.kind(),
                            value,
                            // The seller always sees what they earn.
                            line.visible() || line.incentive(),
                            line.incentive(),
                            line.adBudget());
                })
                .toList());
    }
    /** What a seller can choose from. */
    @Transactional(readOnly = true)
    public List<SalesViews.OnSale> onSale(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return plans.findAllByTenantIdOrderByCreatedAt(tenantId).stream()
                .map(plan -> {
                    SaleTerms terms = catalogue.terms(tenantId, plan);
                    return new SalesViews.OnSale(
                            terms.planId(),
                            terms.planName(),
                            terms.price(),
                            terms.incentive(),
                            visibleCosts(terms));
                })
                .toList();
    }

    static List<SalesViews.Line> visibleCosts(SaleTerms terms) {
        return terms.costLines().stream()
                .filter(line -> line.visible() && !line.incentive())
                .map(line -> new SalesViews.Line(line.name(), line.of(terms.price())))
                .toList();
    }

    @Transactional(readOnly = true)
    public SalesViews.Payments payments(UUID userId, UUID tenantId) {
        requireOwner(userId, tenantId);
        Map<UUID, String> members = memberships.findAllWithUserByTenantId(tenantId).stream()
                .collect(Collectors.toMap(TenantMembership::getId, TenantMembership::getDisplayName));
        return new SalesViews.Payments(
                views(payments.findAllByTenantIdAndStatusOrderByCreatedAt(
                        tenantId, PaymentStatus.REPORTED), members),
                views(payments.findTop30ByTenantIdAndStatusNotOrderByDecidedAtDescCreatedAtDesc(
                        tenantId, PaymentStatus.REPORTED), members));
    }

    /** Counts the money, credits the seller and opens the job. Confirming again changes nothing. */
    public void confirm(UUID userId, UUID tenantId, UUID paymentId) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        LeadPayment payment = payment(tenantId, paymentId);
        if (payment.getStatus() == PaymentStatus.CONFIRMED) {
            return;
        }
        requireReported(payment);
        payment.confirm(Instant.now());
        SaleTerms terms = payment.getTerms();
        if (terms == null) {
            return;
        }
        BigDecimal earned = terms.incentive();
        boolean staff = payment.getSellerMembershipId() != null
                && memberships.findByIdAndTenantId(payment.getSellerMembershipId(), tenantId)
                        .filter(member -> member.getRole() != TenantRole.OWNER)
                        .isPresent();
        if (staff && earned.signum() > 0) {
            incentives.save(new Incentive(
                    tenantId, payment.getSellerMembershipId(), paymentId, earned,
                    payment.getPaidOn()));
        }
        openDelivery(tenantId, payment, terms);
    }

    /** Carries on the job that made the sample, if there is one. */
    private void openDelivery(UUID tenantId, LeadPayment payment, SaleTerms terms) {
        Job sample = jobs.findByLeadIdAndPaymentIdIsNull(payment.getLeadId()).orElse(null);
        Job job = sample != null
                ? sample
                : jobs.save(new Job(tenantId, payment.getLeadId(), terms.planName()));
        job.paidBy(payment.getId(), terms.planName());
        // A plan with no services still has to be delivered.
        List<SaleTerms.Step> sold = terms.steps().isEmpty()
                ? List.of(new SaleTerms.Step("Deliver to the client", null, null, null, false))
                : terms.steps();
        // The sample's own steps are already there, finished or not.
        List<SaleTerms.Step> wanted = sample == null
                ? sold
                : sold.stream().filter(step -> !step.beforePayment()).toList();
        int next = steps.findAllByJobIdOrderByPosition(job.getId()).size();
        for (SaleTerms.Step step : wanted) {
            steps.save(new JobStep(tenantId, job.getId(), next++, step));
        }
    }
    public void reject(UUID userId, UUID tenantId, UUID paymentId, String reason) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        LeadPayment payment = payment(tenantId, paymentId);
        if (payment.getStatus() == PaymentStatus.REJECTED) {
            return;
        }
        requireReported(payment);
        payment.reject(
                Instant.now(),
                reason == null || reason.isBlank() ? null : requireText(reason, 500, "a reason"));
        leadService.reopenAfterRejection(payment);
    }

    private List<SalesViews.Payment> views(List<LeadPayment> rows, Map<UUID, String> members) {
        Map<UUID, String> phones = leads
                .findAllById(rows.stream().map(LeadPayment::getLeadId).toList())
                .stream()
                .collect(Collectors.toMap(Lead::getId, Lead::getPhone));
        Map<UUID, String> users =
                rows.isEmpty() ? Map.of() : authorNames.of(rows.get(0).getTenantId());
        return rows.stream()
                .map(payment -> {
                    SaleTerms terms = payment.getTerms();
                    String seller = payment.getSellerMembershipId() != null
                            ? members.get(payment.getSellerMembershipId())
                            : users.get(payment.getCreatedBy());
                    return new SalesViews.Payment(
                            payment.getId(),
                            payment.getLeadId(),
                            phones.get(payment.getLeadId()),
                            payment.getAmount(),
                            terms == null ? null : terms.planName(),
                            terms == null ? null : terms.serviceName(),
                            seller,
                            terms == null ? BigDecimal.ZERO : terms.incentive(),
                            payment.getPaidOn(),
                            payment.getCreatedAt(),
                            payment.getStatus(),
                            payment.getRejectReason());
                })
                .toList();
    }

    private static void requireReported(LeadPayment payment) {
        if (payment.getStatus() != PaymentStatus.REPORTED) {
            throw new ConflictException("This payment has already been decided");
        }
    }

    private LeadPayment payment(UUID tenantId, UUID paymentId) {
        return payments.findByIdAndTenantId(paymentId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
    }

    private Offering offering(UUID tenantId, UUID serviceId) {
        return offerings.findByIdAndTenantId(serviceId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found"));
    }

    private static String optionalText(String text, int max, String what) {
        return text == null || text.isBlank() ? null : requireText(text, max, what);
    }

    private static String requireText(String text, int max, String what) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > max) {
            throw new BadRequestException("Enter " + what + " of up to " + max + " characters");
        }
        return clean;
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, EnumSet.of(TenantRole.OWNER));
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
