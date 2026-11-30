package com.businessos.catalogue;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import java.util.UUID;

/**
 * Optional tenant-scoped category for organizing products and services.
 */
@Entity
@Table(
        name = "catalogue_category",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_catalogue_category_tenant_id_id",
                    columnNames = {"tenant_id", "id"})
        },
        indexes = {
            @Index(
                    name = "idx_catalogue_category_tenant_status_name",
                    columnList = "tenant_id, status, name")
        })
public class CatalogueCategory extends TenantBaseEntity {

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private CatalogueCategoryStatus status;

    protected CatalogueCategory() {}

    public CatalogueCategory(
            UUID tenantId,
            String name,
            String description,
            CatalogueCategoryStatus status) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.name = normalizeRequiredName(name);
        this.description = trimToNull(description);
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    private static String normalizeRequiredName(String rawName) {
        Objects.requireNonNull(rawName, "name must not be null");
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = normalizeRequiredName(name);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = trimToNull(description);
    }

    public CatalogueCategoryStatus getStatus() {
        return status;
    }

    public void setStatus(CatalogueCategoryStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }
}
