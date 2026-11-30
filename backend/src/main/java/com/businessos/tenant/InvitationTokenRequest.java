package com.businessos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload carrying a raw invitation token in JSON request bodies.
 */
public record InvitationTokenRequest(
        @NotBlank(message = "Invitation token is required")
        @Size(max = 512, message = "Invitation token is invalid")
        String token) {}
