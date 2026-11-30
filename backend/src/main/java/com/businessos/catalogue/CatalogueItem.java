package com.businessos.catalogue;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Generic tenant-scoped catalogue offering representing either a {@code PRODUCT} or a {@code SERVICE}.
 */
@Entity
@Table(
        name = "catalogue_item",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_catalogue_item_tenant_id_id",
                    columnNames = {"tenant_id", "id"})
        },
        indexes = {
            @Index(
                    name = "idx_catalogue_item_tenant_status_name",
                    columnList = "tenant_id, status, name"),
            @Index(
                    name = "idx_catalogue_item_tenant_type_category",
                    columnList = "tenant_id, item_type, category_id")
        })
public class CatalogueItem extends TenantBaseEntity {

    @Column(name = "category_id")
    private UUID categoryId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false, length = 32)
    private CatalogueItemType itemType;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "sku", length = 64)
    private String sku;

    @Column(name = "price_amount", precision = 12, scale = 2)
    private BigDecimal priceAmount;

    @Column(name = "currency_code", length = 3)
    private String currencyCode;

    @Column(name = "unit_label", length = 40)
    private String unitLabel;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(name = "is_available", nullable = false)
    private boolean available = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private CatalogueItemStatus status;

    protected CatalogueItem() {}

    public CatalogueItem(
            UUID tenantId,
            CatalogueItemType itemType,
            String name,
            CatalogueItemStatus status) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.itemType = Objects.requireNonNull(itemType, "itemType must not be null");
        this.name = normalizeRequiredName(name);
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

    public UUID getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(UUID categoryId) {
        this.categoryId = categoryId;
    }

    public CatalogueItemType getItemType() {
        return itemType;
    }

    public void setItemType(CatalogueItemType itemType) {
        this.itemType = Objects.requireNonNull(itemType, "itemType must not be null");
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

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        String normalized = trimToNull(sku);
        if (normalized != null && this.itemType == CatalogueItemType.SERVICE) {
            throw new IllegalArgumentException("sku is only supported for PRODUCT items");
        }
        this.sku = normalized;
    }

    public BigDecimal getPriceAmount() {
        return priceAmount;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setPricing(BigDecimal priceAmount, String currencyCode) {
        String normalizedCurrency = trimToNull(currencyCode);
        if (normalizedCurrency != null) {
            normalizedCurrency = normalizedCurrency.toUpperCase(Locale.ROOT);
        }
        if ((priceAmount == null) != (normalizedCurrency == null)) {
            throw new IllegalArgumentException(
                    "priceAmount and currencyCode must either both be provided or both be null");
        }
        if (priceAmount != null && priceAmount.signum() < 0) {
            throw new IllegalArgumentException("priceAmount must not be negative");
        }
        this.priceAmount = priceAmount;
        this.currencyCode = normalizedCurrency;
    }

    public String getUnitLabel() {
        return unitLabel;
    }

    public void setUnitLabel(String unitLabel) {
        this.unitLabel = trimToNull(unitLabel);
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(Integer durationMinutes) {
        if (durationMinutes != null) {
            if (this.itemType == CatalogueItemType.PRODUCT) {
                throw new IllegalArgumentException(
                        "durationMinutes is only supported for SERVICE items");
            }
            if (durationMinutes <= 0) {
                throw new IllegalArgumentException("durationMinutes must be positive");
            }
        }
        this.durationMinutes = durationMinutes;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public CatalogueItemStatus getStatus() {
        return status;
    }

    public void setStatus(CatalogueItemStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }
}
