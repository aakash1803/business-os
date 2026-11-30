package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import java.util.UUID;

/**
 * Persisted enablement state of a predefined {@link BusinessCapability} within a tenant.
 */
@Entity
@Table(
        name = "tenant_capability",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_tenant_capability_tenant_key",
                    columnNames = {"tenant_id", "capability"})
        })
public class TenantCapability extends TenantBaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "capability", nullable = false, updatable = false, length = 64)
    private BusinessCapability capability;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    protected TenantCapability() {}

    public TenantCapability(UUID tenantId, BusinessCapability capability, boolean enabled) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.capability = Objects.requireNonNull(capability, "capability must not be null");
        this.enabled = enabled;
    }

    public BusinessCapability getCapability() {
        return capability;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
