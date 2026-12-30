package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A record that incentives were paid. No money moves through the application. */
@Entity
@Table(name = "payout")
public class Payout extends TenantBaseEntity {

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "paid_on", nullable = false, updatable = false)
    private LocalDate paidOn;

    protected Payout() {}

    Payout(UUID tenantId, UUID membershipId, BigDecimal amount, LocalDate paidOn) {
        setTenantId(tenantId);
        this.membershipId = membershipId;
        this.amount = amount;
        this.paidOn = paidOn;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }
}
