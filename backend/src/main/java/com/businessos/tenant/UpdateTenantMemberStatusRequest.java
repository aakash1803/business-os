package com.businessos.tenant;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for activating or suspending a tenant membership.
 */
public record UpdateTenantMemberStatusRequest(
        @NotNull(message = "Status is required") TenantMembershipStatus status) {}
