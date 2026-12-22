package com.businessos.order;

import com.businessos.order.OrderService.OrderItemInput;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Line-item input within a {@link CreateOrderRequest}; prices and snapshots are resolved server-side.
 */
public record CreateOrderItemRequest(
        @NotNull(message = "Catalogue item ID is required") UUID catalogueItemId,
        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Item quantity must be greater than zero")
        @Max(
                value = OrderService.MAX_ITEM_QUANTITY,
                message = "Item quantity must not exceed 100000")
        Integer quantity) {

    OrderItemInput toServiceInput() {
        return new OrderItemInput(catalogueItemId, quantity);
    }
}
