package com.businessos.operating;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;

/**
 * Request payload representing a single same-day operating shift window.
 */
public record OperatingShiftRequest(
        @Size(max = 64, message = "Shift label must not exceed 64 characters")
        String label,
        @NotNull(message = "Shift openTime is required")
        LocalTime openTime,
        @NotNull(message = "Shift closeTime is required")
        LocalTime closeTime) {

    OperatingConfigurationService.ShiftInput toServiceInput() {
        return new OperatingConfigurationService.ShiftInput(label, openTime, closeTime);
    }
}
