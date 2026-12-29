package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Money a lead has paid. {@code createdBy} is who recorded it. */
@Entity
@Table(name = "lead_payment")
public class LeadPayment extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "lead_id", nullable = false, updatable = false)
    private UUID leadId;

    @Column(name = "amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    /** The date by the business's own clock. */
    @Column(name = "paid_on", nullable = false, updatable = false)
    private LocalDate paidOn;

    protected LeadPayment() {}

    LeadPayment(UUID tenantId, UUID leadId, BigDecimal amount, LocalDate paidOn) {
        this.tenantId = tenantId;
        this.leadId = leadId;
        this.amount = amount;
        this.paidOn = paidOn;
    }

    public UUID getLeadId() {
        return leadId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }
}
