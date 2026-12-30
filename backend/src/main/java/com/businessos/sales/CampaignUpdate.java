package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** One entry about how a campaign is going. {@code spent} is the total so far. */
@Entity
@Table(name = "campaign_update")
public class CampaignUpdate extends TenantBaseEntity {

    @Column(name = "step_id", nullable = false, updatable = false)
    private UUID stepId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = false, length = 20)
    private CampaignStatus status;

    @Column(name = "spent", updatable = false, precision = 12, scale = 2)
    private BigDecimal spent;

    @Column(name = "results", updatable = false, length = 2000)
    private String results;

    @Column(name = "feedback", updatable = false, length = 2000)
    private String feedback;

    protected CampaignUpdate() {}

    CampaignUpdate(
            UUID tenantId,
            UUID stepId,
            CampaignStatus status,
            BigDecimal spent,
            String results,
            String feedback) {
        setTenantId(tenantId);
        this.stepId = stepId;
        this.status = status;
        this.spent = spent;
        this.results = results;
        this.feedback = feedback;
    }

    public UUID getStepId() {
        return stepId;
    }

    public CampaignStatus getStatus() {
        return status;
    }

    public BigDecimal getSpent() {
        return spent;
    }

    public String getResults() {
        return results;
    }

    public String getFeedback() {
        return feedback;
    }
}
