package com.businessos.order;

import com.businessos.customer.CustomerType;
import com.businessos.order.OrderService.OrderDetails;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Full order detail response including customer snapshots, lifecycle timestamps, and line items.
 */
public record OrderResponse(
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
        List<OrderItemResponse> items,
        Instant createdAt,
        Instant updatedAt) {

    public OrderResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static OrderResponse from(OrderDetails details) {
        SalesOrder order = details.order();
        return new OrderResponse(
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
                details.items().stream().map(OrderItemResponse::from).toList(),
                order.getCreatedAt(),
                order.getUpdatedAt());
    }
}
