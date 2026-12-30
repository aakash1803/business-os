package com.businessos.lead;

import com.businessos.tenant.Permission;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.tenant.BusinessClock;
import com.businessos.tenant.TenantService;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the business has been paid. Owner only. */
@Service
@Profile("!test")
public class LeadRevenueService {

    private final TenantService tenantService;
    private final BusinessClock clock;
    private final CustomerAuthorNames authorNames;
    private final LeadRepository leadRepository;
    private final LeadPaymentRepository paymentRepository;

    public LeadRevenueService(
            TenantService tenantService,
            BusinessClock clock,
            CustomerAuthorNames authorNames,
            LeadRepository leadRepository,
            LeadPaymentRepository paymentRepository) {
        this.tenantService = tenantService;
        this.clock = clock;
        this.authorNames = authorNames;
        this.leadRepository = leadRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public RevenueResponse revenue(UUID userId, UUID tenantId, LocalDate requested) {
        tenantService.requirePermission(userId, tenantId, Permission.REVENUE_VIEW);
        ZoneId zone = clock.zoneOf(tenantId);
        LocalDate today = LocalDate.now(zone);
        LocalDate date = Objects.requireNonNullElse(requested, today);
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        // A week can start or end outside the year.
        LocalDate from = earlier(monday, date.withDayOfYear(1));
        LocalDate to = later(monday.plusDays(6), date.with(TemporalAdjusters.lastDayOfYear()));
        // Only money the owner has confirmed counts.
        List<LeadPayment> payments = paymentRepository
                .findAllByTenantIdAndPaidOnBetweenOrderByCreatedAt(tenantId, from, to)
                .stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.CONFIRMED)
                .toList();
        List<LeadPayment> ofDay =
                payments.stream().filter(p -> p.getPaidOn().equals(date)).toList();

        // Opening hours of a usual day, stretched to take in anything paid outside them.
        Function<LeadPayment, Integer> hourOf = p -> p.getCreatedAt().atZone(zone).getHour();
        int first = Math.min(9, ofDay.stream().mapToInt(hourOf::apply).min().orElse(9));
        int last = Math.max(20, ofDay.stream().mapToInt(hourOf::apply).max().orElse(20));
        List<RevenueResponse.Point> hours = new ArrayList<>();
        for (int hour = first; hour <= last; hour++) {
            int wanted = hour;
            hours.add(new RevenueResponse.Point(
                    (hour % 12 == 0 ? 12 : hour % 12) + (hour < 12 ? " am" : " pm"),
                    sum(ofDay, p -> hourOf.apply(p) == wanted)));
        }

        List<RevenueResponse.Point> week = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate on = monday.plusDays(i);
            week.add(new RevenueResponse.Point(
                    on.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    sum(payments, p -> p.getPaidOn().equals(on))));
        }
        List<RevenueResponse.Point> month = new ArrayList<>();
        for (int i = 1; i <= date.lengthOfMonth(); i++) {
            LocalDate on = date.withDayOfMonth(i);
            month.add(new RevenueResponse.Point(
                    String.valueOf(i), sum(payments, p -> p.getPaidOn().equals(on))));
        }
        List<RevenueResponse.Point> year = new ArrayList<>();
        for (Month of : Month.values()) {
            year.add(new RevenueResponse.Point(
                    of.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    sum(payments, p -> p.getPaidOn().getYear() == date.getYear()
                            && p.getPaidOn().getMonth() == of)));
        }

        Map<UUID, String> names = authorNames.of(tenantId);
        Map<UUID, String> phones = leadRepository
                .findAllById(ofDay.stream().map(LeadPayment::getLeadId).toList())
                .stream()
                .collect(Collectors.toMap(Lead::getId, Lead::getPhone));
        return new RevenueResponse(
                date,
                today,
                zone.getId(),
                period(hours),
                period(week),
                period(month),
                period(year),
                ofDay.reversed().stream()
                        .map(p -> new RevenueResponse.Payment(
                                p.getLeadId(),
                                phones.get(p.getLeadId()),
                                p.getAmount(),
                                names.get(p.getCreatedBy()),
                                p.getCreatedAt()))
                        .toList());
    }

    private static RevenueResponse.Period period(List<RevenueResponse.Point> points) {
        return new RevenueResponse.Period(
                points.stream()
                        .map(RevenueResponse.Point::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                points);
    }

    private static BigDecimal sum(List<LeadPayment> payments, Predicate<LeadPayment> wanted) {
        return payments.stream()
                .filter(wanted)
                .map(LeadPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
