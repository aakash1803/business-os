package com.businessos.customer;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Request payload for assigning an existing tag to a customer.
 */
public record AssignCustomerTagRequest(
        @NotNull(message = "Tag ID is required")
        UUID tagId) {}
