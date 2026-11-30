package com.businessos.catalogue;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for activating or deactivating a catalogue category.
 */
public record UpdateCatalogueCategoryStatusRequest(
        @NotNull(message = "Status is required") CatalogueCategoryStatus status) {}
