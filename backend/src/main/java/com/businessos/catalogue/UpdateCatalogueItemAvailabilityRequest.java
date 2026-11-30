package com.businessos.catalogue;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for toggling operational availability of a catalogue item.
 */
public record UpdateCatalogueItemAvailabilityRequest(
        @NotNull(message = "Available flag is required") Boolean available) {}
