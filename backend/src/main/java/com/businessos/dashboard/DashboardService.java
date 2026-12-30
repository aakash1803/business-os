package com.businessos.dashboard;

import com.businessos.customer.CustomerAuthorNames;
import com.businessos.lead.Lead;
import com.businessos.lead.LeadActivity;
import com.businessos.lead.LeadPayment;
import com.businessos.lead.LeadPaymentRepository;
import com.businessos.lead.LeadRepository;
import com.businessos.lead.PaymentStatus;
import com.businessos.tenant.BusinessClock;
import com.businessos.tenant.Permission;
import com.businessos.tenant.TenantService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only. Each part is filled only for someone allowed to see it. */
@Service
@Profile("!test")
public class DashboardService {

    private static final int PERIOD = 30;
    private static final int CALL_DAYS = 84;

    private final TenantService tenantService;
    private final BusinessClock clock;
    private final DashboardRepository figures;
    private final LeadPaymentRepository payments;
    private final LeadRepository leads;
    private final CustomerAuthorNames authorNames;

    public DashboardService(
            TenantService tenantService,
            BusinessClock clock,
            DashboardRepository figures,
            LeadPaymentRepository payments,
            LeadRepository leads,
            CustomerAuthorNames authorNames) {
        this.tenantService = tenantService;
        this.clock = clock;
        this.figures = figures;
        this.payments = payments;
        this.leads = leads;
        this.authorNames = authorNames;
    }

    @Transactional(readOnly = true)
    public DashboardView view(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        ZoneId zone = clock.zoneOf(tenantId);
        LocalDate today = clock.today(tenantId);
        boolean seesLeads =
                tenantService.hasPermission(userId, tenantId, Permission.LEADS_VIEW_ALL);
        List<DashboardView.DayCount> calls = figures
                .callsPerDay(
                        tenantId,
                        seesLeads ? "" : userId.toString(),
                        zone.getId(),
                        today.minusDays(CALL_DAYS - 1).atStartOfDay(zone).toInstant())
                .stream()
                .map(row -> new DashboardView.DayCount(row.getDay().toLocalDate(), row.getCount()))
                .toList();
        return new DashboardView(
                today,
                tenantService.hasPermission(userId, tenantId, Permission.REVENUE_VIEW)
                        ? money(tenantId, today)
                        : null,
                seesLeads ? leads(tenantId, today, zone) : null,
                calls,
                seesLeads ? recent(tenantId) : null);
    }

    private DashboardView.Money money(UUID tenantId, LocalDate today) {
        LocalDate first = today.minusDays(2 * PERIOD - 1);
        List<LeadPayment> confirmed = payments
                .findAllByTenantIdAndPaidOnBetweenOrderByCreatedAt(tenantId, first, today)
                .stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.CONFIRMED)
                .toList();
        Map<LocalDate, List<LeadPayment>> byDay =
                confirmed.stream().collect(Collectors.groupingBy(LeadPayment::getPaidOn));
        List<DashboardView.Day> days = first.datesUntil(today.plusDays(1))
                .map(date -> {
                    List<LeadPayment> paid = byDay.getOrDefault(date, List.of());
                    return new DashboardView.Day(date, total(paid), paid.size());
                })
                .toList();
        LocalDate current = today.minusDays(PERIOD - 1);
        Map<String, BigDecimal> services = new LinkedHashMap<>();
        for (LeadPayment payment : confirmed) {
            if (!payment.getPaidOn().isBefore(current)) {
                String name = payment.getTerms() == null || payment.getTerms().serviceName() == null
                        ? "No service"
                        : payment.getTerms().serviceName();
                services.merge(name, payment.getAmount(), BigDecimal::add);
            }
        }
        return new DashboardView.Money(
                days,
                services.entrySet()
                        .stream()
                        .map(entry -> new DashboardView.Share(entry.getKey(), entry.getValue()))
                        .sorted(Comparator.comparing(DashboardView.Share::amount).reversed())
                        .toList());
    }

    private DashboardView.Leads leads(UUID tenantId, LocalDate today, ZoneId zone) {
        var end = today.plusDays(1).atStartOfDay(zone).toInstant();
        var start = today.minusDays(PERIOD - 1).atStartOfDay(zone).toInstant();
        var before = today.minusDays(2 * PERIOD - 1).atStartOfDay(zone).toInstant();
        return new DashboardView.Leads(
                figures.leadStages(tenantId)
                        .stream()
                        .map(row -> new DashboardView.Stage(
                                row.getName(), row.getCategory(), row.getCount()))
                        .toList(),
                figures.leadsAdded(tenantId, start, end),
                figures.leadsAdded(tenantId, before, start));
    }

    private List<DashboardView.Activity> recent(UUID tenantId) {
        List<LeadActivity> latest = figures.recentActivity(tenantId);
        Map<UUID, String> phones = leads
                .findAllById(latest.stream().map(LeadActivity::getLeadId).toList())
                .stream()
                .collect(Collectors.toMap(Lead::getId, Lead::getPhone));
        Map<UUID, String> names = latest.isEmpty() ? Map.of() : authorNames.of(tenantId);
        return latest.stream()
                .map(activity -> new DashboardView.Activity(
                        activity.getType().name(),
                        phones.get(activity.getLeadId()),
                        activity.getStatus() == null ? null : activity.getStatus().getName(),
                        names.get(activity.getCreatedBy()),
                        activity.getCreatedAt()))
                .toList();
    }

    private static BigDecimal total(List<LeadPayment> paid) {
        return paid.stream().map(LeadPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
