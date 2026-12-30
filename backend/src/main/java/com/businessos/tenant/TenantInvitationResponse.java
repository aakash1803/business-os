package com.businessos.tenant;

import java.util.List;
import java.time.Instant;
import java.util.UUID;

/**
 * Safe response representation of a tenant invitation without token material.
 */
public record TenantInvitationResponse(
        UUID invitationId,
        UUID tenantId,
        String email,
        TenantRole role,
        TenantInvitationStatus status,
        Instant expiresAt,
        UUID invitedByUserId,
        Instant acceptedAt,
        UUID acceptedByUserId,
        Instant revokedAt,
        UUID revokedByUserId,
        Instant createdAt,
        Instant updatedAt,
        List<RoleRef> roles) {

    public static TenantInvitationResponse from(TenantTeamService.InvitationSummaryResult result) {
        return new TenantInvitationResponse(
                result.invitationId(),
                result.tenantId(),
                result.email(),
                result.role(),
                result.status(),
                result.expiresAt(),
                result.invitedByUserId(),
                result.acceptedAt(),
                result.acceptedByUserId(),
                result.revokedAt(),
                result.revokedByUserId(),
                result.createdAt(),
                result.updatedAt(),
                result.roles());
    }
}
