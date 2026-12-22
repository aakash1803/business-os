package com.businessos.order;

import com.businessos.catalogue.CatalogueItemType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response representation of an immutable order line-item snapshot.
 */
public record OrderItemResponse(
        UUID id,
        UUID tenantId,
        UUID orderId,
        Integer lineNumber,
        UUID catalogueItemId,
        CatalogueItemType itemType,
        String itemName,
        String itemDescription,
        String sku,
        String unitLabel,
        Integer durationMinutes,
        BigDecimal unitPrice,
        String currencyCode,
        Integer quantity,
        BigDecimal lineTotal,
        Instant createdAt,
        Instant updatedAt) {

    public static OrderItemResponse from(SalesOrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getTenantId(),
                item.getOrderId(),
                item.getLineNumber(),
                item.getCatalogueItemId(),
                item.getItemType(),
                item.getItemName(),
                item.getItemDescription(),
                item.getSku(),
                item.getUnitLabel(),
                item.getDurationMinutes(),
                OrderRequestSupport.normalizeAmountForPresentation(
                        item.getUnitPrice(), item.getCurrencyCode()),
                item.getCurrencyCode(),
                item.getQuantity(),
                OrderRequestSupport.normalizeAmountForPresentation(
                        item.getLineTotal(), item.getCurrencyCode()),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
