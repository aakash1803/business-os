package com.businessos.order;

import com.businessos.customer.CustomerType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Summary response representation used for paginated tenant order listings.
 */
public record OrderSummaryResponse(
        UUID id,
        UUID tenantId,
        String orderNumber,
        UUID customerId,
        String customerNameSnapshot,
        CustomerType customerTypeSnapshot,
        OrderStatus status,
        String currencyCode,
        BigDecimal totalAmount,
        String notes,
        String cancellationReason,
        Instant confirmedAt,
        Instant completedAt,
        Instant cancelledAt,
        Instant createdAt,
        Instant updatedAt) {

    public static OrderSummaryResponse from(SalesOrder order) {
        return new OrderSummaryResponse(
                order.getId(),
                order.getTenantId(),
                order.getOrderNumber(),
                order.getCustomerId(),
                order.getCustomerNameSnapshot(),
                order.getCustomerTypeSnapshot(),
                order.getStatus(),
                order.getCurrencyCode(),
                OrderRequestSupport.normalizeAmountForPresentation(
                        order.getTotalAmount(), order.getCurrencyCode()),
                order.getNotes(),
                order.getCancellationReason(),
                order.getConfirmedAt(),
                order.getCompletedAt(),
                order.getCancelledAt(),
                order.getCreatedAt(),
                order.getUpdatedAt());
    }
}
