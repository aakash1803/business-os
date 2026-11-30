package com.businessos.tenant;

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
        Instant updatedAt) {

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
                result.updatedAt());
    }
}
