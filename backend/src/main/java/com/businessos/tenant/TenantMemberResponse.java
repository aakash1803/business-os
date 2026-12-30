package com.businessos.tenant;

import java.util.List;
import java.time.Instant;
import java.util.UUID;

/**
 * Response representation of a tenant membership and minimal member identity fields.
 */
public record TenantMemberResponse(
        UUID membershipId,
        UUID tenantId,
        UUID userId,
        String email,
        String name,
        TenantRole role,
        TenantMembershipStatus status,
        Instant createdAt,
        Instant updatedAt,
        // Both are null unless the owner is asking.
        Boolean onboardingPending,
        Details details,
        List<RoleRef> roles) {

    /** What an employee entered during onboarding. */
    public record Details(
            String firstName,
            String lastName,
            String address,
            String block,
            String city,
            String state,
            String pincode,
            String phone) {}

    public static TenantMemberResponse from(TenantTeamService.TenantMemberResult result) {
        return new TenantMemberResponse(
                result.membershipId(),
                result.tenantId(),
                result.userId(),
                result.email(),
                result.name(),
                result.role(),
                result.status(),
                result.createdAt(),
                result.updatedAt(),
                result.onboardingPending(),
                result.details(),
                result.roles());
    }
}
