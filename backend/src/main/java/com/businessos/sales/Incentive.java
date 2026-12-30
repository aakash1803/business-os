package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Money an employee has earned. Never edited. */
@Entity
@Table(name = "incentive")
public class Incentive extends TenantBaseEntity {

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;

    @Column(name = "amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "earned_on", nullable = false, updatable = false)
    private LocalDate earnedOn;

    protected Incentive() {}

    Incentive(UUID tenantId, UUID membershipId, UUID paymentId, BigDecimal amount, LocalDate on) {
        setTenantId(tenantId);
        this.membershipId = membershipId;
        this.paymentId = paymentId;
        this.amount = amount;
        this.earnedOn = on;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getEarnedOn() {
        return earnedOn;
    }
}
