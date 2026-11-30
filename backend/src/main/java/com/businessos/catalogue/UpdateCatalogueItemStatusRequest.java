package com.businessos.catalogue;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for activating or deactivating a catalogue item.
 */
public record UpdateCatalogueItemStatusRequest(
        @NotNull(message = "Status is required") CatalogueItemStatus status) {}
