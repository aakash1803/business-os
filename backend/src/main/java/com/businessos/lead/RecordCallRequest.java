package com.businessos.lead;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/** {@code status} applies only to a connected call. */
public record RecordCallRequest(
        @NotNull(message = "Outcome is required") CallOutcome outcome,
        UUID statusId,
        LocalDate followUpDate,
        @Size(max = 2000, message = "Note must not exceed 2000 characters") String note) {}
