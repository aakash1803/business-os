package com.businessos.tenant;

/**
 * Role assigned to an {@link com.businessos.user.AppUser} within a {@link Tenant}.
 */
public enum TenantRole {
    OWNER,
    /** An employee. What they may do comes from their {@link StaffRole roles}. */
    STAFF
}
