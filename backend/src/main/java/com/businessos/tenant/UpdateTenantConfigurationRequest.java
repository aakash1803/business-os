package com.businessos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating tenant operational configuration.
 */
public record UpdateTenantConfigurationRequest(
        @NotBlank(message = "Preferred language is required")
        @Size(max = 35, message = "Preferred language must not exceed 35 characters")
        @ValidLanguageTag
        String preferredLanguage,
        @NotBlank(message = "Timezone is required")
        @Size(max = 64, message = "Timezone must not exceed 64 characters")
        @ValidTimezone
        String timezone) {}
