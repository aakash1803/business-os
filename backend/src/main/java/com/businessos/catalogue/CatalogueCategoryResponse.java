package com.businessos.catalogue;

import java.time.Instant;
import java.util.UUID;

/**
 * Response representation of a tenant-scoped catalogue category.
 */
public record CatalogueCategoryResponse(
        UUID id,
        UUID tenantId,
        String name,
        String description,
        CatalogueCategoryStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public static CatalogueCategoryResponse from(CatalogueCategory category) {
        return new CatalogueCategoryResponse(
                category.getId(),
                category.getTenantId(),
                category.getName(),
                category.getDescription(),
                category.getStatus(),
                category.getCreatedAt(),
                category.getUpdatedAt());
    }
}
