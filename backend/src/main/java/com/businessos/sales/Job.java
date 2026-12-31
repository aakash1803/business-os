package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import com.businessos.lead.SaleTerms;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The work for one client: samples before payment, then what the confirmed sale delivers. */
@Entity
@Table(name = "job")
public class Job extends TenantBaseEntity {

    @Column(name = "lead_id", nullable = false, updatable = false)
    private UUID leadId;

    /** Null until a payment for this work is confirmed. */
    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "business_details", length = 4000)
    private String businessDetails;

    @Column(name = "language", length = 40)
    private String language;

    /** Actual spend by cost line position. A line with no entry counts as planned. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actual_costs", nullable = false)
    private Map<Integer, BigDecimal> actualCosts = new HashMap<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private JobStatus status = JobStatus.TODO;

    @Column(name = "assignee_membership_id")
    private UUID assigneeMembershipId;

    /** What was agreed when the work was generated. Null for work made any other way. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "terms")
    private SaleTerms terms;

    @Column(name = "agreed_amount", precision = 12, scale = 2)
    private BigDecimal agreedAmount;

    protected Job() {}

    Job(UUID tenantId, UUID leadId, String title) {
        setTenantId(tenantId);
        this.leadId = leadId;
        this.title = title;
    }

    void paidBy(UUID payment, String planName) {
        paymentId = payment;
        title = planName;
    }

    void describe(String details, String inLanguage) {
        businessDetails = details;
        language = inLanguage;
    }

    void agree(SaleTerms sold, BigDecimal amount) {
        terms = sold;
        agreedAmount = amount;
        title = sold.planName();
    }

    void move(JobStatus to) {
        status = to;
    }

    void assignTo(UUID membershipId) {
        assigneeMembershipId = membershipId;
    }

    public JobStatus getStatus() {
        return status;
    }

    public UUID getAssigneeMembershipId() {
        return assigneeMembershipId;
    }

    public SaleTerms getTerms() {
        return terms;
    }

    public BigDecimal getAgreedAmount() {
        return agreedAmount;
    }

    public UUID getLeadId() {
        return leadId;
    }

    public String getBusinessDetails() {
        return businessDetails;
    }

    public String getLanguage() {
        return language;
    }

    void spent(Map<Integer, BigDecimal> actual) {
        actualCosts = actual;
    }

    public Map<Integer, BigDecimal> getActualCosts() {
        return actualCosts;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public String getTitle() {
        return title;
    }
}
