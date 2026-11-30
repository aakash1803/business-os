package com.businessos.order;

import com.businessos.catalogue.CatalogueItemType;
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
import java.util.regex.Pattern;

/**
 * Immutable line-item snapshot belonging to a {@link SalesOrder}, capturing product or service
 * details, unit price, currency, quantity, and computed line total at order creation time.
 */
@Entity
@Table(
        name = "sales_order_item",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_sales_order_item_line",
                    columnNames = {"tenant_id", "order_id", "line_number"})
        },
        indexes = {
            @Index(
                    name = "idx_sales_order_item_tenant_order",
                    columnList = "tenant_id, order_id, line_number"),
            @Index(
                    name = "idx_sales_order_item_tenant_catalogue",
                    columnList = "tenant_id, catalogue_item_id")
        })
public class SalesOrderItem extends TenantBaseEntity {

    private static final Pattern CURRENCY_CODE_PATTERN = Pattern.compile("^[A-Z]{3}$");

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "line_number", nullable = false, updatable = false)
    private Integer lineNumber;

    @Column(name = "catalogue_item_id", nullable = false, updatable = false)
    private UUID catalogueItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false, updatable = false, length = 32)
    private CatalogueItemType itemType;

    @Column(name = "item_name", nullable = false, updatable = false, length = 160)
    private String itemName;

    @Column(name = "item_description", updatable = false, length = 2000)
    private String itemDescription;

    @Column(name = "sku", updatable = false, length = 64)
    private String sku;

    @Column(name = "unit_label", updatable = false, length = 40)
    private String unitLabel;

    @Column(name = "duration_minutes", updatable = false)
    private Integer durationMinutes;

    @Column(name = "unit_price", nullable = false, updatable = false, precision = 13, scale = 3)
    private BigDecimal unitPrice;

    @Column(name = "currency_code", nullable = false, updatable = false, length = 3)
    private String currencyCode;

    @Column(name = "quantity", nullable = false, updatable = false)
    private Integer quantity;

    @Column(name = "line_total", nullable = false, updatable = false, precision = 18, scale = 3)
    private BigDecimal lineTotal;

    protected SalesOrderItem() {}

    public SalesOrderItem(
            UUID tenantId,
            UUID orderId,
            int lineNumber,
            UUID catalogueItemId,
            CatalogueItemType itemType,
            String itemName,
            String itemDescription,
            String sku,
            String unitLabel,
            Integer durationMinutes,
            BigDecimal unitPrice,
            String currencyCode,
            int quantity) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.orderId = Objects.requireNonNull(orderId, "orderId must not be null");
        if (lineNumber <= 0) {
            throw new IllegalArgumentException("lineNumber must be positive");
        }
        this.lineNumber = lineNumber;
        this.catalogueItemId =
                Objects.requireNonNull(catalogueItemId, "catalogueItemId must not be null");
        this.itemType = Objects.requireNonNull(itemType, "itemType must not be null");
        this.itemName = normalizeRequired(itemName, "itemName");
        this.itemDescription = trimToNull(itemDescription);

        String normalizedSku = trimToNull(sku);
        if (normalizedSku != null && this.itemType == CatalogueItemType.SERVICE) {
            throw new IllegalArgumentException("sku is only supported for PRODUCT order items");
        }
        this.sku = normalizedSku;

        this.unitLabel = trimToNull(unitLabel);

        if (durationMinutes != null) {
            if (this.itemType == CatalogueItemType.PRODUCT) {
                throw new IllegalArgumentException(
                        "durationMinutes is only supported for SERVICE order items");
            }
            if (durationMinutes <= 0) {
                throw new IllegalArgumentException("durationMinutes must be positive");
            }
        }
        this.durationMinutes = durationMinutes;

        Objects.requireNonNull(unitPrice, "unitPrice must not be null");
        if (unitPrice.signum() < 0) {
            throw new IllegalArgumentException("unitPrice must not be negative");
        }
        this.unitPrice = unitPrice;
        this.currencyCode = normalizeCurrency(currencyCode);

        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        this.quantity = quantity;
        this.lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
    }

    private static String normalizeRequired(String rawValue, String fieldName) {
        Objects.requireNonNull(rawValue, fieldName + " must not be null");
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return trimmed;
    }

    private static String normalizeCurrency(String rawCurrency) {
        String normalized = normalizeRequired(rawCurrency, "currencyCode").toUpperCase(Locale.ROOT);
        if (!CURRENCY_CODE_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("currencyCode must be a 3-letter uppercase ISO code");
        }
        return normalized;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public Integer getLineNumber() {
        return lineNumber;
    }

    public UUID getCatalogueItemId() {
        return catalogueItemId;
    }

    public CatalogueItemType getItemType() {
        return itemType;
    }

    public String getItemName() {
        return itemName;
    }

    public String getItemDescription() {
        return itemDescription;
    }

    public String getSku() {
        return sku;
    }

    public String getUnitLabel() {
        return unitLabel;
    }

    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }
}
