package com.businessos.customer;

import java.time.Instant;
import java.util.UUID;

/**
 * Customer note representation exposed by REST endpoints.
 */
public record CustomerNoteResponse(
        UUID id,
        UUID tenantId,
        UUID customerId,
        String content,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy) {

    public static CustomerNoteResponse from(CustomerNote note) {
        return new CustomerNoteResponse(
                note.getId(),
                note.getTenantId(),
                note.getCustomerId(),
                note.getContent(),
                note.getCreatedAt(),
                note.getCreatedBy(),
                note.getUpdatedAt(),
                note.getUpdatedBy());
    }
}
