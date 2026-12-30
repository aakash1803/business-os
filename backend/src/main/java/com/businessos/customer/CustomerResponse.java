package com.businessos.customer;

import com.businessos.lead.LeadStatusView;
import java.time.Instant;
import java.util.Map;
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
        // Name of the person who added the customer.
        String addedBy,
        // Set in the customer list for customers that are leads.
        LeadStatusView leadStatus,
        Instant updatedAt,
        UUID updatedBy) {

    public static CustomerResponse from(Customer customer, Map<UUID, String> names) {
        return from(customer, names, Map.of());
    }

    public static CustomerResponse from(
            Customer customer, Map<UUID, String> names, Map<UUID, LeadStatusView> leadStatuses) {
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
                names.get(customer.getCreatedBy()),
                leadStatuses.get(customer.getId()),
                customer.getUpdatedAt(),
                customer.getUpdatedBy());
    }
}
