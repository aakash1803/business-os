package com.businessos.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-tenant monotonic sequence counter used to allocate collision-free human-readable order
 * numbers without leaking order volume across tenants.
 */
@Entity
@Table(name = "tenant_order_counter")
public class TenantOrderCounter {

    @Id
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "next_number", nullable = false)
    private long nextNumber = 1L;

    protected TenantOrderCounter() {}

    public TenantOrderCounter(UUID tenantId) {
        this(tenantId, 1L);
    }

    public TenantOrderCounter(UUID tenantId, long nextNumber) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId must not be null");
        setNextNumber(nextNumber);
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public long getNextNumber() {
        return nextNumber;
    }

    public void setNextNumber(long nextNumber) {
        if (nextNumber <= 0L) {
            throw new IllegalArgumentException("nextNumber must be positive");
        }
        this.nextNumber = nextNumber;
    }

    public long allocateNextNumber() {
        long allocated = this.nextNumber;
        this.nextNumber = allocated + 1L;
        return allocated;
    }
}
