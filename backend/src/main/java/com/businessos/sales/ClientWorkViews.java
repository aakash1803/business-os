package com.businessos.sales;

import com.businessos.lead.LeadService;
import com.businessos.lead.ServiceType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the client work page shows. */
public final class ClientWorkViews {

    private ClientWorkViews() {}

    /** {@code started} is false, and there are no steps, until someone starts the work. */
    public record Work(
            UUID leadId,
            String name,
            String phone,
            boolean started,
            boolean canStart,
            boolean paid,
            String businessDetails,
            String language,
            List<Step> steps,
            boolean canPay,
            LeadService.PaymentState payment) {}

    /** {@code editable} is true while the seller may still change the step. */
    public record Step(
            UUID id,
            String title,
            String instructions,
            ServiceType type,
            String prompt,
            boolean editable,
            Instant completedAt,
            String completedBy,
            List<Version> versions) {}

    public record Version(
            UUID id,
            int number,
            String content,
            String fileName,
            Long fileSize,
            Instant at,
            String by,
            boolean approved) {}

    /** One line of a seller's own list. */
    public record Mine(
            UUID leadId, String name, String phone, boolean paid, int done, int total) {}
}
