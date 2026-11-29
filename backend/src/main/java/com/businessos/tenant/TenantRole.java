package com.businessos.tenant;

/**
 * Role assigned to an {@link com.businessos.user.AppUser} within a {@link Tenant}.
 */
public enum TenantRole {
    OWNER,
    ADMIN,
    MANAGER,
    STAFF
}
