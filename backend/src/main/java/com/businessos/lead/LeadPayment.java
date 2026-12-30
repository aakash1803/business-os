package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private PaymentStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "terms", updatable = false)
    private SaleTerms terms;

    @Column(name = "seller_membership_id", updatable = false)
    private UUID sellerMembershipId;

    @Column(name = "previous_status_id", updatable = false)
    private UUID previousStatusId;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    protected LeadPayment() {}

    LeadPayment(
            UUID tenantId,
            UUID leadId,
            BigDecimal amount,
            LocalDate paidOn,
            SaleTerms terms,
            UUID sellerMembershipId,
            UUID previousStatusId) {
        this.tenantId = tenantId;
        this.leadId = leadId;
        this.amount = amount;
        this.paidOn = paidOn;
        this.terms = terms;
        this.sellerMembershipId = sellerMembershipId;
        this.previousStatusId = previousStatusId;
        this.status = PaymentStatus.REPORTED;
    }

    public void confirm(Instant at) {
        status = PaymentStatus.CONFIRMED;
        decidedAt = at;
    }

    public void reject(Instant at, String reason) {
        status = PaymentStatus.REJECTED;
        decidedAt = at;
        rejectReason = reason;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public SaleTerms getTerms() {
        return terms;
    }

    public UUID getSellerMembershipId() {
        return sellerMembershipId;
    }

    public UUID getPreviousStatusId() {
        return previousStatusId;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getRejectReason() {
        return rejectReason;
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
