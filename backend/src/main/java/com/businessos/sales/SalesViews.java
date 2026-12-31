package com.businessos.sales;

import com.businessos.lead.PaymentStatus;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the services and sales screens show. */
public final class SalesViews {

    private SalesViews() {}

    /** Everything the owner sets. */
    public record Setup(BigDecimal gstPercent, List<Service> services, List<Plan> plans) {}

    public record Service(
            UUID id,
            String name,
            ServiceType type,
            String prompt,
            String instructions,
            boolean beforePayment,
            BigDecimal price) {}

    public record Plan(
            UUID id,
            String name,
            BigDecimal price,
            List<UUID> serviceIds,
            List<SaleTerms.CostLine> costLines) {}

    /** A plan as a seller sees it: no hidden costs and no profit. */
    public record OnSale(
            UUID planId,
            String name,
            BigDecimal price,
            BigDecimal incentive,
            List<Line> costs) {}

    public record Line(String name, BigDecimal amount) {}

    /** Owner only. */
    public record Payment(
            UUID id,
            UUID leadId,
            String phone,
            BigDecimal amount,
            String planName,
            String serviceName,
            String seller,
            BigDecimal incentive,
            LocalDate paidOn,
            Instant at,
            PaymentStatus status,
            String rejectReason,
            /* What the plan costs, to compare with what was received. */
            BigDecimal planPrice,
            String reference,
            String recordedBy,
            String decidedBy,
            Instant decidedAt) {}

    public record Payments(List<Payment> waiting, List<Payment> decided) {}

    public enum StepState {
        /** Content the seller makes on the client's page. */
        SELLER,
        /** An earlier step is not done. */
        LOCKED,
        /** Ready to give to someone. */
        WAITING,
        ASSIGNED,
        DONE
    }

    /** {@code costs} is null unless the owner is looking. */
    public record Job(
            UUID id, String title, String phone, UUID leadId, boolean done, List<Step> steps, List<Cost> costs) {}

    /** {@code line} is the cost line's position in what was sold. */
    public record Cost(int line, String name, BigDecimal planned, BigDecimal actual) {}

    public record Step(
            UUID id,
            String title,
            String details,
            StepState state,
            String assignee,
            LocalDate date,
            ServiceType type) {}
}
