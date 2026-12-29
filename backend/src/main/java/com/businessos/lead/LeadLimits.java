package com.businessos.lead;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** How many leads each person gets a day. A null {@code limit} means the default. */
public record LeadLimits(
        @Min(value = 0, message = "Count cannot be negative")
        @Max(value = 500, message = "Count cannot exceed 500")
        int defaultLimit,
        @NotNull List<@Valid Employee> employees) {

    public record Employee(
            @NotNull UUID membershipId,
            String name,
            @Min(value = 0, message = "Count cannot be negative")
            @Max(value = 500, message = "Count cannot exceed 500")
            Integer limit) {}
}
