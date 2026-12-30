package com.businessos.tenant;

import java.util.UUID;

/** A new business, so that other parts can set up their defaults in the same transaction. */
public record TenantCreated(UUID tenantId) {}
