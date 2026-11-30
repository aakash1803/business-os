package com.businessos.operating;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/**
 * Request payload for updating an existing date-specific operating schedule exception.
 */
public record UpdateOperatingScheduleExceptionRequest(
        @NotNull(message = "exceptionDate is required")
        LocalDate exceptionDate,
        @NotNull(message = "exceptionType is required")
        OperatingExceptionType exceptionType,
        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason,
        @Valid
        List<OperatingShiftRequest> shifts) {

    OperatingConfigurationService.ExceptionInput toServiceInput() {
        List<OperatingConfigurationService.ShiftInput> shiftInputs = shifts == null
                ? List.of()
                : shifts.stream().map(OperatingShiftRequest::toServiceInput).toList();
        return new OperatingConfigurationService.ExceptionInput(
                exceptionDate, exceptionType, reason, shiftInputs);
    }
}
