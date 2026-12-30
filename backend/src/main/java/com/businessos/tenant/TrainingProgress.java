package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An item one employee has marked done. */
@Entity
@Table(name = "training_progress")
public class TrainingProgress extends TenantBaseEntity {

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "completed_at", nullable = false, updatable = false)
    private Instant completedAt;

    protected TrainingProgress() {}

    TrainingProgress(UUID tenantId, UUID membershipId, UUID itemId, Instant completedAt) {
        setTenantId(tenantId);
        this.membershipId = membershipId;
        this.itemId = itemId;
        this.completedAt = completedAt;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
