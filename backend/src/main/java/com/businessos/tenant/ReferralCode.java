package com.businessos.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A code that grants a subscription at no cost. Managed directly in the database. */
@Entity
@Table(name = "referral_code")
public class ReferralCode {

    @Id
    @Column(name = "code", nullable = false, length = 64)
    private String code;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "max_redemptions")
    private Integer maxRedemptions;

    @Column(name = "expires_at")
    private Instant expiresAt;

    protected ReferralCode() {}

    boolean isUsableAt(Instant now) {
        return active && (expiresAt == null || expiresAt.isAfter(now));
    }

    Integer getMaxRedemptions() {
        return maxRedemptions;
    }
}
