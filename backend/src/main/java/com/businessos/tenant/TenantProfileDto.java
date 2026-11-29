package com.businessos.tenant;

import java.util.UUID;

/**
 * Business profile response for a single active tenant workspace.
 */
public record TenantProfileDto(
        UUID tenantId,
        String description,
        String phone,
        String email,
        String website,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String postalCode,
        String countryCode) {}
