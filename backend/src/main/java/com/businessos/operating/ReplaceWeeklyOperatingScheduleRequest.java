package com.businessos.operating;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Request payload for replacing a tenant's complete seven-day operating schedule.
 */
public record ReplaceWeeklyOperatingScheduleRequest(
        @NotNull(message = "Days list is required")
        @NotEmpty(message = "Days list must contain all seven days")
        @Valid
        List<OperatingDayScheduleRequest> days) {}
