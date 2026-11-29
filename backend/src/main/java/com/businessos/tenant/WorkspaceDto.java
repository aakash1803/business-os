package com.businessos.tenant;

import java.util.UUID;

/**
 * Workspace summary exposed to authenticated users without internal entities or tokens.
 */
public record WorkspaceDto(
        UUID tenantId,
        String name,
        BusinessType businessType,
        TenantRole role) {}
