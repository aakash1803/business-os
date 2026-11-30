package com.businessos.tenant;

import java.time.Instant;

/**
 * Response representation of a predefined workspace capability and its enablement state.
 */
public record TenantCapabilityResponse(
        BusinessCapability capability,
        String label,
        String description,
        boolean enabled,
        Instant updatedAt) {

    public static TenantCapabilityResponse from(TenantCapabilityService.CapabilityResult result) {
        return new TenantCapabilityResponse(
                result.capability(),
                result.label(),
                result.description(),
                result.enabled(),
                result.updatedAt());
    }
}
