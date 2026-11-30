package com.businessos.order;

import com.businessos.common.TenantBaseEntity;
import com.businessos.customer.CustomerType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Generic tenant-scoped customer order supporting mixed products and services in a single
 * currency while preserving customer snapshot metadata and authoritative backend totals.
 */
@Entity
@Table(
        name = "sales_order",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_sales_order_tenant_id_id",
                    columnNames = {"tenant_id", "id"}),
            @UniqueConstraint(
                    name = "uk_sales_order_tenant_id_currency",
                    columnNames = {"tenant_id", "id", "currency_code"}),
            @UniqueConstraint(
                    name = "uk_sales_order_tenant_order_number",
                    columnNames = {"tenant_id", "order_number"})
        },
        indexes = {
            @Index(
                    name = "idx_sales_order_tenant_created",
                    columnList = "tenant_id, created_at"),
            @Index(
                    name = "idx_sales_order_tenant_status_created",
                    columnList = "tenant_id, status, created_at"),
            @Index(
                    name = "idx_sales_order_tenant_customer",
                    columnList = "tenant_id, customer_id, created_at")
        })
public class SalesOrder extends TenantBaseEntity {

    private static final Pattern CURRENCY_CODE_PATTERN = Pattern.compile("^[A-Z]{3}$");

    @Column(name = "order_number", nullable = false, updatable = false, length = 32)
    private String orderNumber;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "customer_name_snapshot", nullable = false, updatable = false, length = 255)
    private String customerNameSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "customer_type_snapshot", nullable = false, updatable = false, length = 32)
    private CustomerType customerTypeSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private OrderStatus status;

    @Column(name = "currency_code", nullable = false, updatable = false, length = 3)
    private String currencyCode;

    @Column(name = "total_amount", nullable = false, precision = 20, scale = 3)
    private BigDecimal totalAmount;

    @Column(name = "notes", length = 2000)
    private String notes;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    protected SalesOrder() {}

    public SalesOrder(
            UUID tenantId,
            String orderNumber,
            UUID customerId,
            String customerNameSnapshot,
            CustomerType customerTypeSnapshot,
            OrderStatus status,
            String currencyCode,
            BigDecimal totalAmount) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.orderNumber = normalizeRequired(orderNumber, "orderNumber");
        this.customerId = Objects.requireNonNull(customerId, "customerId must not be null");
        this.customerNameSnapshot = normalizeRequired(customerNameSnapshot, "customerNameSnapshot");
        this.customerTypeSnapshot =
                Objects.requireNonNull(customerTypeSnapshot, "customerTypeSnapshot must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.currencyCode = normalizeCurrency(currencyCode);
        setTotalAmount(totalAmount);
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

    public String getOrderNumber() {
        return orderNumber;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public String getCustomerNameSnapshot() {
        return customerNameSnapshot;
    }

    public CustomerType getCustomerTypeSnapshot() {
        return customerTypeSnapshot;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        Objects.requireNonNull(totalAmount, "totalAmount must not be null");
        if (totalAmount.signum() < 0) {
            throw new IllegalArgumentException("totalAmount must not be negative");
        }
        this.totalAmount = totalAmount;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = trimToNull(notes);
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = trimToNull(cancellationReason);
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(Instant confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
    }
}
