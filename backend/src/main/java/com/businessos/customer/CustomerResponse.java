package com.businessos.customer;

import java.time.Instant;
import java.util.UUID;

/**
 * Customer representation exposed by REST endpoints without internal persistence proxies.
 */
public record CustomerResponse(
        UUID id,
        UUID tenantId,
        CustomerType customerType,
        String displayName,
        String firstName,
        String lastName,
        String email,
        String phone,
        CustomerStatus status,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy) {

    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getTenantId(),
                customer.getCustomerType(),
                customer.getDisplayName(),
                customer.getFirstName(),
                customer.getLastName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getStatus(),
                customer.getCreatedAt(),
                customer.getCreatedBy(),
                customer.getUpdatedAt(),
                customer.getUpdatedBy());
    }
}
