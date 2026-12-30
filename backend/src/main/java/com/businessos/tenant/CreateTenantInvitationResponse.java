package com.businessos.tenant;

import java.util.List;
import java.time.Instant;
import java.util.UUID;

/**
 * Response returned once on invitation creation containing the shareable raw token.
 */
public record CreateTenantInvitationResponse(
        UUID invitationId,
        UUID tenantId,
        String email,
        TenantRole role,
        TenantInvitationStatus status,
        String invitationToken,
        Instant expiresAt,
        UUID invitedByUserId,
        Instant createdAt,
        List<RoleRef> roles) {

    public static CreateTenantInvitationResponse from(
            TenantTeamService.InvitationCreatedResult result) {
        return new CreateTenantInvitationResponse(
                result.invitationId(),
                result.tenantId(),
                result.email(),
                result.role(),
                result.status(),
                result.rawToken(),
                result.expiresAt(),
                result.invitedByUserId(),
                result.createdAt(),
                result.roles());
    }
}
