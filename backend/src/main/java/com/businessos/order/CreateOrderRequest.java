package com.businessos.order;

import com.businessos.order.OrderService.CreateOrderInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Request payload for creating a new customer order from existing catalogue items.
 */
public record CreateOrderRequest(
        @NotNull(message = "Customer ID is required") UUID customerId,
        @Size(
                max = OrderService.MAX_NOTES_LENGTH,
                message = "Notes must not exceed 2000 characters")
        String notes,
        @NotEmpty(message = "At least one catalogue item is required")
        @Size(
                max = OrderService.MAX_ORDER_ITEMS,
                message = "An order cannot contain more than 100 items")
        List<@Valid @NotNull(message = "Order item must not be null") CreateOrderItemRequest>
                items) {

    public CreateOrderRequest {
        notes = OrderRequestSupport.trimToNull(notes);
    }

    CreateOrderInput toServiceInput() {
        return new CreateOrderInput(
                customerId,
                notes,
                items.stream().map(CreateOrderItemRequest::toServiceInput).toList());
    }
}
