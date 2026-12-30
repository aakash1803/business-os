package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.lead.LeadPayment;
import com.businessos.lead.LeadPaymentRepository;
import com.businessos.lead.PaymentStatus;
import com.businessos.lead.SaleTerms;
import com.businessos.task.IncentiveState;
import com.businessos.task.TaskService;
import com.businessos.tenant.BusinessClock;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Incentives earned and paid, and the profit only the owner sees. */
@Service
@Profile("!test")
@Transactional
public class MoneyService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final BusinessClock clock;
    private final TaskService taskService;
    private final LeadPaymentRepository payments;
    private final JobRepository jobs;
    private final IncentiveRepository incentives;
    private final PayoutRepository payouts;

    public MoneyService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            BusinessClock clock,
            TaskService taskService,
            LeadPaymentRepository payments,
            JobRepository jobs,
            IncentiveRepository incentives,
            PayoutRepository payouts) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.clock = clock;
        this.taskService = taskService;
        this.payments = payments;
        this.jobs = jobs;
        this.incentives = incentives;
        this.payouts = payouts;
    }

    @Transactional(readOnly = true)
    public MoneyViews.Mine mine(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        UUID membershipId =
                memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
        List<Incentive> rows =
                incentives.findAllByTenantIdAndMembershipId(tenantId, membershipId);
        LocalDate today = clock.today(tenantId);
        return new MoneyViews.Mine(
                sum(rows.stream().filter(row -> row.getEarnedOn().equals(today)).toList()),
                sum(rows.stream()
                        .filter(row -> row.getEarnedOn().getYear() == today.getYear()
                                && row.getEarnedOn().getMonth() == today.getMonth())
                        .toList()),
                sum(rows.stream()
                        .filter(row -> row.getEarnedOn().getYear() == today.getYear())
                        .toList()),
                sum(rows.stream().filter(row -> row.getPayoutId() == null).toList()),
                sum(rows.stream().filter(row -> row.getPayoutId() != null).toList()),
                earnings(tenantId, rows));
    }

    @Transactional(readOnly = true)
    public MoneyViews.Owed owed(UUID userId, UUID tenantId) {
        requireOwner(userId, tenantId);
        Map<UUID, String> names = names(tenantId);
        List<Incentive> unpaid = incentives.findAllByTenantId(tenantId).stream()
                .filter(row -> row.getPayoutId() == null)
                .toList();
        return new MoneyViews.Owed(
                taskService.incentiveClaims(tenantId).stream()
                        .map(claim -> new MoneyViews.Approval(
                                claim.taskId(), names.get(claim.membershipId()), claim.title(),
                                claim.date(), claim.amount()))
                        .toList(),
                unpaid.stream()
                        .collect(Collectors.groupingBy(Incentive::getMembershipId))
                        .entrySet()
                        .stream()
                        .map(entry -> new MoneyViews.Due(
                                entry.getKey(), names.get(entry.getKey()), sum(entry.getValue()),
                                earnings(tenantId, entry.getValue())))
                        .sorted(Comparator.comparing(
                                MoneyViews.Due::name, String.CASE_INSENSITIVE_ORDER))
                        .toList(),
                payouts.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .limit(50)
                        .map(payout -> new MoneyViews.Paid(
                                names.get(payout.getMembershipId()), payout.getAmount(),
                                payout.getPaidOn()))
                        .toList());
    }

    /** Approving creates the earning; doing it twice creates one. */
    public void decide(UUID userId, UUID tenantId, UUID taskId, IncentiveState decision) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        TaskService.Claim claim = taskService.decideIncentive(tenantId, taskId, decision);
        if (claim != null && decision == IncentiveState.APPROVED) {
            incentives.save(Incentive.forTask(
                    tenantId, claim.membershipId(), taskId, claim.amount(), clock.today(tenantId)));
        }
    }

    /**
     * Records that exactly the listed earnings were paid, so anything earned after the owner looked
     * stays due.
     */
    public void pay(UUID userId, UUID tenantId, UUID membershipId, Collection<UUID> incentiveIds) {
        requireOwner(userId, tenantId);
        lock(tenantId);
        List<Incentive> rows = incentives
                .findAllByTenantIdAndMembershipId(tenantId, membershipId)
                .stream()
                .filter(row -> incentiveIds.contains(row.getId()))
                .toList();
        if (rows.isEmpty() || rows.size() != incentiveIds.stream().distinct().count()) {
            throw new ResourceNotFoundException("Incentive not found");
        }
        if (rows.stream().anyMatch(row -> row.getPayoutId() != null)) {
            throw new ConflictException("Some of this is already marked paid");
        }
        Payout payout = payouts.save(
                new Payout(tenantId, membershipId, sum(rows), clock.today(tenantId)));
        rows.forEach(row -> row.settle(payout.getId()));
    }

    @Transactional(readOnly = true)
    public MoneyViews.Profit profit(UUID userId, UUID tenantId, LocalDate from, LocalDate to) {
        requireOwner(userId, tenantId);
        LocalDate today = clock.today(tenantId);
        LocalDate start = from == null ? today.withDayOfMonth(1) : from;
        LocalDate end = to == null ? today : to;
        if (end.isBefore(start)) {
            throw new BadRequestException("The end date is before the start date");
        }
        List<LeadPayment> sold = payments
                .findAllByTenantIdAndPaidOnBetweenOrderByCreatedAt(tenantId, start, end)
                .stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.CONFIRMED)
                .toList();
        Map<UUID, Job> jobByPayment = jobs
                .findAllByPaymentIdIn(sold.stream().map(LeadPayment::getId).toList())
                .stream()
                .collect(Collectors.toMap(Job::getPaymentId, Function.identity()));
        List<Incentive> all = incentives.findAllByTenantId(tenantId);
        Map<UUID, BigDecimal> bySale = all.stream()
                .filter(row -> row.getPaymentId() != null)
                .collect(Collectors.toMap(Incentive::getPaymentId, Incentive::getAmount));
        Map<UUID, String> names = names(tenantId);

        Sum totals = new Sum();
        Map<String, Sum> byService = new LinkedHashMap<>();
        Map<String, Sum> byEmployee = new LinkedHashMap<>();
        for (LeadPayment payment : sold) {
            SaleTerms terms = payment.getTerms();
            Job job = jobByPayment.get(payment.getId());
            BigDecimal gst = BigDecimal.ZERO;
            BigDecimal costs = BigDecimal.ZERO;
            if (terms != null) {
                gst = gstWithin(payment.getAmount(), terms.gstPercent());
                for (int i = 0; i < terms.costLines().size(); i++) {
                    SaleTerms.CostLine line = terms.costLines().get(i);
                    // The incentive counts only as far as one was really earned.
                    if (!line.incentive()) {
                        BigDecimal actual = job == null ? null : job.getActualCosts().get(i);
                        costs = costs.add(actual != null ? actual : line.of(terms.price()));
                    }
                }
            }
            BigDecimal incentive = bySale.getOrDefault(payment.getId(), BigDecimal.ZERO);
            String service = terms == null || terms.serviceName() == null
                    ? "No service"
                    : terms.serviceName();
            String seller = payment.getSellerMembershipId() == null
                    ? "Owner or unassigned"
                    : names.get(payment.getSellerMembershipId());
            for (Sum sum : List.of(
                    totals,
                    byService.computeIfAbsent(service, key -> new Sum()),
                    byEmployee.computeIfAbsent(seller, key -> new Sum()))) {
                sum.add(payment.getAmount(), gst, costs, incentive);
            }
        }
        BigDecimal taskIncentives = sum(all.stream()
                .filter(row -> row.getTaskId() != null
                        && !row.getEarnedOn().isBefore(start)
                        && !row.getEarnedOn().isAfter(end))
                .toList());
        return new MoneyViews.Profit(
                start,
                end,
                totals.totals(),
                taskIncentives,
                totals.totals().profit().subtract(taskIncentives),
                (int) sold.stream().filter(payment -> payment.getTerms() == null).count(),
                rows(byService),
                rows(byEmployee));
    }

    /** The tax inside a price that already includes it. */
    static BigDecimal gstWithin(BigDecimal price, BigDecimal percent) {
        return price.multiply(percent)
                .divide(BigDecimal.valueOf(100).add(percent), 2, RoundingMode.HALF_UP);
    }

    private static List<MoneyViews.Row> rows(Map<String, Sum> sums) {
        return sums.entrySet().stream()
                .map(entry -> new MoneyViews.Row(entry.getKey(), entry.getValue().totals()))
                .sorted(Comparator.comparing(
                        (MoneyViews.Row row) -> row.totals().revenue()).reversed())
                .toList();
    }

    private static final class Sum {
        private int sales;
        private BigDecimal revenue = BigDecimal.ZERO;
        private BigDecimal gst = BigDecimal.ZERO;
        private BigDecimal costs = BigDecimal.ZERO;
        private BigDecimal incentives = BigDecimal.ZERO;

        void add(BigDecimal amount, BigDecimal tax, BigDecimal cost, BigDecimal incentive) {
            sales++;
            revenue = revenue.add(amount);
            gst = gst.add(tax);
            costs = costs.add(cost);
            incentives = incentives.add(incentive);
        }

        MoneyViews.Totals totals() {
            return new MoneyViews.Totals(
                    sales, revenue, gst, costs, incentives,
                    revenue.subtract(gst).subtract(costs).subtract(incentives));
        }
    }

    private List<MoneyViews.Earning> earnings(UUID tenantId, List<Incentive> rows) {
        Map<UUID, LocalDate> paidOn = payouts.findAllByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .collect(Collectors.toMap(Payout::getId, Payout::getPaidOn));
        Map<UUID, String> sold = jobs
                .findAllByPaymentIdIn(rows.stream()
                        .map(Incentive::getPaymentId)
                        .filter(java.util.Objects::nonNull)
                        .toList())
                .stream()
                .collect(Collectors.toMap(Job::getPaymentId, Job::getTitle));
        Map<UUID, String> done = taskService.titles(rows.stream()
                .map(Incentive::getTaskId)
                .filter(java.util.Objects::nonNull)
                .toList());
        return rows.stream()
                .sorted(Comparator.comparing(Incentive::getEarnedOn)
                        .thenComparing(Incentive::getCreatedAt)
                        .reversed())
                .map(row -> new MoneyViews.Earning(
                        row.getId(),
                        row.getTaskId() != null
                                ? "Task: " + done.get(row.getTaskId())
                                : "Sale: " + sold.getOrDefault(row.getPaymentId(), "payment"),
                        row.getAmount(),
                        row.getEarnedOn(),
                        row.getPayoutId() == null ? null : paidOn.get(row.getPayoutId())))
                .toList();
    }

    private static BigDecimal sum(List<Incentive> rows) {
        return rows.stream()
                .map(Incentive::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Map<UUID, String> names(UUID tenantId) {
        return memberships.findAllWithUserByTenantId(tenantId).stream()
                .collect(Collectors.toMap(TenantMembership::getId, TenantMembership::getDisplayName));
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, EnumSet.of(TenantRole.OWNER));
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
