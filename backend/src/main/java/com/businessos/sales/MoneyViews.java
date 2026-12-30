package com.businessos.sales;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the incentive and profit screens show. */
public final class MoneyViews {

    private MoneyViews() {}

    public record Earning(
            UUID id, String source, BigDecimal amount, LocalDate earnedOn, LocalDate paidOn) {}

    /** An employee's own earnings. */
    public record Mine(
            BigDecimal today,
            BigDecimal month,
            BigDecimal year,
            BigDecimal pending,
            BigDecimal paid,
            List<Earning> earnings) {}

    public record Approval(
            UUID taskId, String name, String title, LocalDate date, BigDecimal amount) {}

    public record Due(UUID membershipId, String name, BigDecimal amount, List<Earning> earnings) {}

    public record Paid(String name, BigDecimal amount, LocalDate paidOn) {}

    public record Owed(List<Approval> approvals, List<Due> due, List<Paid> paid) {}

    /** {@code costs} includes actual spend where it was entered. */
    public record Totals(
            int sales,
            BigDecimal revenue,
            BigDecimal gst,
            BigDecimal costs,
            BigDecimal incentives,
            BigDecimal profit) {}

    public record Row(String name, Totals totals) {}

    /**
     * {@code taskIncentives} are not tied to a sale and come off {@code net}. {@code withoutPlan}
     * payments were recorded with no plan, so no GST or cost is known for them.
     */
    public record Profit(
            LocalDate from,
            LocalDate to,
            Totals totals,
            BigDecimal taskIncentives,
            BigDecimal net,
            int withoutPlan,
            List<Row> byService,
            List<Row> byEmployee) {}
}
