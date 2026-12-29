package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A record of one upload. */
@Entity
@Table(name = "lead_import")
public class LeadImport extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "total", nullable = false, updatable = false)
    private int total;

    @Column(name = "added", nullable = false, updatable = false)
    private int added;

    @Column(name = "duplicate", nullable = false, updatable = false)
    private int duplicate;

    @Column(name = "invalid", nullable = false, updatable = false)
    private int invalid;

    protected LeadImport() {}

    LeadImport(UUID tenantId, int total, int added, int duplicate, int invalid) {
        this.tenantId = tenantId;
        this.total = total;
        this.added = added;
        this.duplicate = duplicate;
        this.invalid = invalid;
    }
}
