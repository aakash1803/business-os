package com.businessos.customer;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for transitioning a customer between ACTIVE and INACTIVE states.
 */
public record UpdateCustomerStatusRequest(
        @NotNull(message = "Status is required")
        CustomerStatus status) {}
