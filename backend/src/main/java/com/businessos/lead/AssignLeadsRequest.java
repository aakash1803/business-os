package com.businessos.lead;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** A null {@code membershipId} returns the leads to the pool. */
public record AssignLeadsRequest(
        @NotEmpty(message = "Choose at least one lead")
        @Size(max = 500, message = "Assign at most 500 leads at a time")
        List<UUID> leadIds,
        UUID membershipId) {}
