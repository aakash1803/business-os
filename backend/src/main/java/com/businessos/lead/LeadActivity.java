package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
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

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", updatable = false, length = 32)
    private CallOutcome outcome;

    @ManyToOne
    @JoinColumn(name = "status_id", updatable = false)
    private LeadStatus status;

    @Column(name = "follow_up_date", updatable = false)
    private LocalDate followUpDate;

    @Column(name = "note", updatable = false, length = 2000)
    private String note;

    @Column(name = "amount", updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    protected LeadActivity() {}

    static LeadActivity payment(UUID tenantId, UUID leadId, BigDecimal amount) {
        LeadActivity activity = new LeadActivity(tenantId, leadId, LeadActivityType.PAYMENT, null);
        activity.amount = amount;
        return activity;
    }

    void describe(String text) {
        note = text == null || text.isBlank() ? null : text.trim();
    }

    public BigDecimal getAmount() {
        return amount;
    }

    static LeadActivity call(Lead lead, UUID tenantId, CallOutcome outcome, String note) {
        LeadActivity activity =
                new LeadActivity(tenantId, lead.getId(), LeadActivityType.CALL, null);
        activity.outcome = outcome;
        activity.status = lead.getStatus();
        activity.followUpDate = lead.getNextFollowUpDate();
        activity.note = note;
        return activity;
    }

    LeadActivity(UUID tenantId, UUID leadId, LeadActivityType type, UUID membershipId) {
        this.tenantId = tenantId;
        this.leadId = leadId;
        this.type = type;
        this.membershipId = membershipId;
    }

    public UUID getLeadId() {
        return leadId;
    }

    public LeadActivityType getType() {
        return type;
    }

    public CallOutcome getOutcome() {
        return outcome;
    }

    public LeadStatus getStatus() {
        return status;
    }

    public LocalDate getFollowUpDate() {
        return followUpDate;
    }

    public String getNote() {
        return note;
    }

    public UUID getMembershipId() {
        return membershipId;
    }
}
