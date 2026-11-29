package com.businessos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a new tenant workspace.
 */
public record CreateTenantRequest(
        @NotBlank(message = "Business name must not be blank")
        @Size(max = 255, message = "Business name must not exceed 255 characters")
        String name,
        @NotNull(message = "Business type is required")
        BusinessType businessType) {}
