package com.businessos.operating;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Date-specific operating schedule exception exposed by REST endpoints.
 */
public record OperatingScheduleExceptionResponse(
        UUID id,
        UUID tenantId,
        LocalDate exceptionDate,
        OperatingExceptionType exceptionType,
        String reason,
        List<OperatingShiftDto> shifts,
        Instant createdAt,
        Instant updatedAt) {

    public static OperatingScheduleExceptionResponse from(
            OperatingConfigurationService.ExceptionResult result) {
        return new OperatingScheduleExceptionResponse(
                result.id(),
                result.tenantId(),
                result.exceptionDate(),
                result.exceptionType(),
                result.reason(),
                result.shifts().stream().map(OperatingShiftDto::from).toList(),
                result.createdAt(),
                result.updatedAt());
    }
}
