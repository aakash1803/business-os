package com.businessos.tenant;

import java.util.List;
import java.time.Instant;

/**
 * Safe invitation preview payload shown before or during Cognito sign-in and acceptance.
 */
public record InvitationInspectionResponse(
        String tenantName,
        String email,
        TenantRole role,
        TenantInvitationStatus status,
        Instant expiresAt,
        List<RoleRef> roles) {

    public static InvitationInspectionResponse from(
            TenantTeamService.InvitationInspectionResult result) {
        return new InvitationInspectionResponse(
                result.tenantName(),
                result.email(),
                result.role(),
                result.status(),
                result.expiresAt(),
                result.roles());
    }
}
