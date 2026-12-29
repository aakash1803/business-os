package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** An employee's own daily count, replacing the business default. */
@Entity
@Table(name = "lead_daily_limit")
public class LeadDailyLimit extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "daily_limit", nullable = false)
    private int dailyLimit;

    protected LeadDailyLimit() {}

    LeadDailyLimit(UUID tenantId, UUID membershipId, int dailyLimit) {
        this.tenantId = tenantId;
        this.membershipId = membershipId;
        this.dailyLimit = dailyLimit;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public int getDailyLimit() {
        return dailyLimit;
    }

    void setDailyLimit(int limit) {
        dailyLimit = limit;
    }
}
