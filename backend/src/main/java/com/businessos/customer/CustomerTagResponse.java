package com.businessos.customer;

import java.time.Instant;
import java.util.UUID;

/**
 * Customer tag representation exposed by REST endpoints.
 */
public record CustomerTagResponse(
        UUID id,
        UUID tenantId,
        String name,
        String color,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy) {

    public static CustomerTagResponse from(CustomerTag tag) {
        return new CustomerTagResponse(
                tag.getId(),
                tag.getTenantId(),
                tag.getName(),
                tag.getColor(),
                tag.getCreatedAt(),
                tag.getCreatedBy(),
                tag.getUpdatedAt(),
                tag.getUpdatedBy());
    }
}
