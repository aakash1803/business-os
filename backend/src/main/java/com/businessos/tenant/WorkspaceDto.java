package com.businessos.tenant;

import java.util.Set;
import java.util.EnumSet;
import java.util.UUID;

/**
 * Workspace summary exposed to authenticated users without internal entities or tokens.
 */
public record WorkspaceDto(
        UUID tenantId,
        String name,
        BusinessType businessType,
        TenantRole role,
        Set<Permission> permissions) {

    /** With the permissions the role has by itself: all for an owner, none for an employee. */
    public WorkspaceDto(UUID tenantId, String name, BusinessType businessType, TenantRole role) {
        this(tenantId, name, businessType, role,
                role == TenantRole.OWNER
                        ? EnumSet.allOf(Permission.class)
                        : EnumSet.noneOf(Permission.class));
    }
}
