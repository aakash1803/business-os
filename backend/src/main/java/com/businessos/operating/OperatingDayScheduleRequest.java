package com.businessos.operating;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.util.List;

/**
 * Request payload for a single day inside a weekly operating schedule replacement.
 */
public record OperatingDayScheduleRequest(
        @NotNull(message = "dayOfWeek is required")
        DayOfWeek dayOfWeek,
        @NotNull(message = "workingDay is required")
        Boolean workingDay,
        @Valid
        List<OperatingShiftRequest> shifts) {

    OperatingConfigurationService.DayScheduleInput toServiceInput() {
        List<OperatingConfigurationService.ShiftInput> shiftInputs = shifts == null
                ? List.of()
                : shifts.stream().map(OperatingShiftRequest::toServiceInput).toList();
        return new OperatingConfigurationService.DayScheduleInput(
                dayOfWeek, Boolean.TRUE.equals(workingDay), shiftInputs);
    }
}
