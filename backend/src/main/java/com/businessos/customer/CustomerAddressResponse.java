package com.businessos.customer;

import java.time.Instant;
import java.util.UUID;

/**
 * Customer address representation exposed by REST endpoints.
 */
public record CustomerAddressResponse(
        UUID id,
        UUID tenantId,
        UUID customerId,
        AddressType addressType,
        String label,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String postalCode,
        String countryCode,
        boolean isPrimary,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy) {

    public static CustomerAddressResponse from(CustomerAddress address) {
        return new CustomerAddressResponse(
                address.getId(),
                address.getTenantId(),
                address.getCustomerId(),
                address.getAddressType(),
                address.getLabel(),
                address.getAddressLine1(),
                address.getAddressLine2(),
                address.getCity(),
                address.getState(),
                address.getPostalCode(),
                address.getCountryCode(),
                address.isPrimary(),
                address.getCreatedAt(),
                address.getCreatedBy(),
                address.getUpdatedAt(),
                address.getUpdatedBy());
    }
}
