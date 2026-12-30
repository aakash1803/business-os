package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** The work a confirmed sale has to deliver. */
@Entity
@Table(name = "job")
public class Job extends TenantBaseEntity {

    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;

    @Column(name = "title", nullable = false, updatable = false, length = 200)
    private String title;

    protected Job() {}

    Job(UUID tenantId, UUID paymentId, String title) {
        setTenantId(tenantId);
        this.paymentId = paymentId;
        this.title = title;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public String getTitle() {
        return title;
    }
}
