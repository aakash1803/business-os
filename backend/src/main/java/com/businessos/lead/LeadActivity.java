package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** One entry in a lead's history. Never changed once written. */
@Entity
@Table(name = "lead_activity")
public class LeadActivity extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "lead_id", nullable = false, updatable = false)
    private UUID leadId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 32)
    private LeadActivityType type;

    @Column(name = "membership_id", updatable = false)
    private UUID membershipId;

    protected LeadActivity() {}

    LeadActivity(UUID tenantId, UUID leadId, LeadActivityType type, UUID membershipId) {
        this.tenantId = tenantId;
        this.leadId = leadId;
        this.type = type;
        this.membershipId = membershipId;
    }

    public LeadActivityType getType() {
        return type;
    }

    public UUID getMembershipId() {
        return membershipId;
    }
}
