package com.businessos.tenant;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Entitlement to run one business. Until a business is created for it, {@code tenantId} is null.
 * A null {@code expiresAt} means it does not expire.
 */
@Entity
@Table(name = "tenant_subscription")
public class TenantSubscription extends BaseEntity {

    public enum Source {
        PAID,
        CODE
    }

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 16)
    private Source source;

    @Column(name = "referral_code", length = 64)
    private String referralCode;

    @Column(name = "expires_at")
    private Instant expiresAt;

    protected TenantSubscription() {}

    public TenantSubscription(UUID userId, UUID tenantId, Source source, String referralCode) {
        this.userId = userId;
        this.tenantId = tenantId;
        this.source = source;
        this.referralCode = referralCode;
    }

    void assignTo(UUID newTenantId) {
        this.tenantId = newTenantId;
    }
}
