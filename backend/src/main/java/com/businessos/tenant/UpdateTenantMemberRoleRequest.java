package com.businessos.tenant;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for changing a tenant member's role.
 */
public record UpdateTenantMemberRoleRequest(
        @NotNull(message = "Role is required") TenantRole role) {}
