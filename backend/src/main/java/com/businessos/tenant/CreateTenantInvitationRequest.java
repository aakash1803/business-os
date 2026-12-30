package com.businessos.tenant;

import java.util.UUID;
import java.util.List;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for creating a team invitation within a tenant.
 */
public record CreateTenantInvitationRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Please provide a valid email address")
        @Size(max = 320, message = "Email must not exceed 320 characters")
        String email,
        List<UUID> roleIds) {

    public CreateTenantInvitationRequest {
        email = email != null ? email.trim() : null;
    }
}
