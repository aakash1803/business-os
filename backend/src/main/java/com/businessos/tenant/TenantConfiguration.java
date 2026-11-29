package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

/**
 * Operational locale and timezone configuration owned by a single {@link Tenant}.
 */
@Entity
@Table(
        name = "tenant_configuration",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_tenant_configuration_tenant_id",
                    columnNames = {"tenant_id"})
        })
public class TenantConfiguration extends TenantBaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_tenant_configuration_tenant"))
    private Tenant tenant;

    @Column(name = "preferred_language", nullable = false, length = 35)
    private String preferredLanguage;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    protected TenantConfiguration() {}

    public TenantConfiguration(UUID tenantId, String preferredLanguage, String timezone) {
        setTenantId(tenantId);
        this.preferredLanguage = preferredLanguage;
        this.timezone = timezone;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }
}
