package com.businessos.tenant;

import java.util.UUID;

/**
 * Locale and timezone configuration response for a single active tenant workspace.
 */
public record TenantConfigurationDto(
        UUID tenantId,
        String preferredLanguage,
        String timezone) {}
