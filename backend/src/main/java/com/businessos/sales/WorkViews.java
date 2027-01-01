package com.businessos.sales;

import com.businessos.lead.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the work board sends. */
public final class WorkViews {

    private WorkViews() {}

    public record Person(UUID membershipId, String name) {}

    public record Board(List<Card> cards, List<Person> people) {}

    public record Card(
            UUID id,
            UUID leadId,
            String title,
            String client,
            String phone,
            JobStatus status,
            UUID assigneeId,
            String assignee,
            int done,
            int total,
            boolean paid,
            boolean generated) {}

    public record Service(
            UUID id,
            String title,
            String details,
            ServiceType type,
            boolean done,
            Instant completedAt,
            String completedBy) {}

    public record Event(String text, String by, Instant at) {}

    /** {@code agreedAmount} is null for work that was not generated from a lead. */
    public record Detail(
            Card card,
            String businessDetails,
            String language,
            List<String> images,
            BigDecimal agreedAmount,
            boolean canPay,
            boolean paymentWaiting,
            boolean canOpenClient,
            List<Service> services,
            List<SalesViews.Cost> costs,
            List<Event> history) {}

    public record PlanOption(UUID planId, String name, BigDecimal price, List<UUID> serviceIds) {}

    /** {@code inEveryPlan} services need not be chosen again beside a plan. */
    public record ServiceOption(UUID id, String name, BigDecimal price, boolean inEveryPlan) {}

    public record Options(List<PlanOption> plans, List<ServiceOption> services) {}
}
