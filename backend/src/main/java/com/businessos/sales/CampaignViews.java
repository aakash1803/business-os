package com.businessos.sales;

import com.businessos.lead.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the campaign screens show. */
public final class CampaignViews {

    private CampaignViews() {}

    /** One campaign in a list. {@code budget} is null if there is none or it is hidden. */
    public record Row(
            UUID stepId,
            String title,
            String plan,
            String client,
            String phone,
            BigDecimal budget,
            String assignee,
            LocalDate date,
            CampaignStatus status,
            BigDecimal spent,
            Instant updatedAt) {}

    public record Campaign(
            Row summary,
            String instructions,
            boolean canUpdate,
            List<Material> materials,
            List<Entry> entries) {}

    /** Something to send out: words or a link, or the name of a file. */
    public record Material(
            String title,
            ServiceType type,
            String content,
            String fileName,
            Long fileSize) {}

    public record Entry(
            CampaignStatus status,
            BigDecimal spent,
            String results,
            String feedback,
            Instant at,
            String by) {}
}
