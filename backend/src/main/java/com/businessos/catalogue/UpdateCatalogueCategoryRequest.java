package com.businessos.catalogue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating a tenant-scoped catalogue category.
 */
public record UpdateCatalogueCategoryRequest(
        @NotBlank(message = "Category name is required")
        @Size(max = 64, message = "Category name must not exceed 64 characters")
        String name,
        @Size(max = 255, message = "Description must not exceed 255 characters")
        String description) {

    public UpdateCatalogueCategoryRequest {
        name = name != null ? name.trim() : null;
        if (description != null) {
            String trimmed = description.trim();
            description = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
