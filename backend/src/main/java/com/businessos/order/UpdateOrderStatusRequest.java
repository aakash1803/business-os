package com.businessos.order;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for transitioning an order's lifecycle status.
 */
public record UpdateOrderStatusRequest(
        @NotNull(message = "Target order status is required") OrderStatus status,
        @Size(
                max = OrderService.MAX_CANCELLATION_REASON_LENGTH,
                message = "Cancellation reason must not exceed 500 characters")
        String cancellationReason) {

    public UpdateOrderStatusRequest {
        cancellationReason = OrderRequestSupport.trimToNull(cancellationReason);
    }
}
