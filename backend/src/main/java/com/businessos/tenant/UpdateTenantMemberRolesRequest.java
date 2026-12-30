package com.businessos.tenant;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** The roles an employee should have, replacing the ones they have. */
public record UpdateTenantMemberRolesRequest(
        @NotNull(message = "Roles are required") List<UUID> roleIds) {}
