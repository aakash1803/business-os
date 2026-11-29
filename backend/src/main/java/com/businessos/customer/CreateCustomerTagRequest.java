package com.businessos.customer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a tenant-scoped customer tag.
 */
public record CreateCustomerTagRequest(
        @NotBlank(message = "Tag name is required")
        @Size(max = 64, message = "Tag name must not exceed 64 characters")
        String name,
        @Size(max = 32, message = "Color must not exceed 32 characters")
        @Pattern(
                regexp = "^(\\s*|\\s*#[0-9A-Fa-f]{6}\\s*)$",
                message = "Color must be a valid hex code (e.g., #RRGGBB)")
        String color) {}
