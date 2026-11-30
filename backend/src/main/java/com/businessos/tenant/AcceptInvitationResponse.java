package com.businessos.tenant;

import java.time.Instant;
import java.util.UUID;

/**
 * Response returned after an authenticated user accepts a tenant invitation.
 */
public record AcceptInvitationResponse(
        WorkspaceDto workspace,
        UUID membershipId,
        TenantMembershipStatus membershipStatus,
        UUID invitationId,
        Instant acceptedAt) {

    public static AcceptInvitationResponse from(
            TenantTeamService.InvitationAcceptanceResult result) {
        return new AcceptInvitationResponse(
                result.workspace(),
                result.membershipId(),
                result.membershipStatus(),
                result.invitationId(),
                result.acceptedAt());
    }
}
