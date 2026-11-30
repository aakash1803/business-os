package com.businessos.tenant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a team invitation within a tenant.
 */
public record CreateTenantInvitationRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Please provide a valid email address")
        @Size(max = 320, message = "Email must not exceed 320 characters")
        String email,
        @NotNull(message = "Role is required")
        TenantRole role) {

    public CreateTenantInvitationRequest {
        email = email != null ? email.trim() : null;
    }
}
