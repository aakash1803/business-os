package com.businessos.tenant;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for enabling or disabling a predefined tenant capability.
 */
public record UpdateTenantCapabilityRequest(
        @NotNull(message = "Enabled flag is required") Boolean enabled) {}
