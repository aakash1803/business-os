package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.UUID;

/** A phone number being worked towards a sale. One per number in each business. */
@Entity
@Table(name = "lead")
public class Lead extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "phone", nullable = false, updatable = false, length = 16)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, updatable = false, length = 32)
    private LeadSource source;

    @ManyToOne(optional = false)
    @JoinColumn(name = "status_id", nullable = false)
    private LeadStatus status;

    @Column(name = "assigned_membership_id")
    private UUID assignedMembershipId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "next_follow_up_date")
    private LocalDate nextFollowUpDate;

    @Column(name = "unanswered_attempts", nullable = false)
    private int unansweredAttempts;

    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Lead() {}

    Lead(UUID tenantId, String phone, LeadSource source, UUID customerId, LeadStatus status) {
        this.tenantId = tenantId;
        this.phone = phone;
        this.source = source;
        this.customerId = customerId;
        this.status = status;
    }

    void assignTo(UUID membershipId) {
        assignedMembershipId = membershipId;
    }

    /** The owner handing the lead out again gives it a fresh set of attempts. */
    void clearReview() {
        if (needsReview) {
            needsReview = false;
            unansweredAttempts = 0;
        }
    }

    void answered(LeadStatus newStatus, LocalDate followUp) {
        status = newStatus;
        nextFollowUpDate = followUp;
        unansweredAttempts = 0;
        needsReview = false;
    }

    void unanswered(LocalDate retryOn, int maxAttempts) {
        unansweredAttempts++;
        needsReview = unansweredAttempts >= maxAttempts;
        nextFollowUpDate = needsReview ? null : retryOn;
    }

    void markWrongNumber(LeadStatus invalid) {
        status = invalid;
        nextFollowUpDate = null;
        needsReview = false;
    }

    public int getUnansweredAttempts() {
        return unansweredAttempts;
    }

    public boolean isNeedsReview() {
        return needsReview;
    }

    public String getPhone() {
        return phone;
    }

    public LeadSource getSource() {
        return source;
    }

    public LeadStatus getStatus() {
        return status;
    }

    public UUID getAssignedMembershipId() {
        return assignedMembershipId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public LocalDate getNextFollowUpDate() {
        return nextFollowUpDate;
    }
}
