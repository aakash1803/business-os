package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The work a confirmed sale has to deliver. */
@Entity
@Table(name = "job")
public class Job extends TenantBaseEntity {

    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;

    @Column(name = "title", nullable = false, updatable = false, length = 200)
    private String title;

    /** Actual spend by cost line position. A line with no entry counts as planned. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actual_costs", nullable = false)
    private Map<Integer, BigDecimal> actualCosts = new HashMap<>();

    protected Job() {}

    Job(UUID tenantId, UUID paymentId, String title) {
        setTenantId(tenantId);
        this.paymentId = paymentId;
        this.title = title;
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
