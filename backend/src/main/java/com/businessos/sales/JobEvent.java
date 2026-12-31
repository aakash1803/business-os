package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** One line of a work card's history. Never edited. */
@Entity
@Table(name = "job_event")
public class JobEvent extends TenantBaseEntity {

    @Column(name = "job_id", nullable = false, updatable = false)
    private UUID jobId;

    @Column(name = "text", nullable = false, updatable = false, length = 300)
    private String text;

    protected JobEvent() {}

    JobEvent(UUID tenantId, UUID jobId, String text) {
        setTenantId(tenantId);
        this.jobId = jobId;
        this.text = text.length() > 300 ? text.substring(0, 300) : text;
    }

    public String getText() {
        return text;
    }
}
