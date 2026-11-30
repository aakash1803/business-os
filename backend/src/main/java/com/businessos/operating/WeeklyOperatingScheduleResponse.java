package com.businessos.operating;

import java.util.List;
import java.util.UUID;

/**
 * Complete tenant weekly operating schedule response including tenant timezone context.
 */
public record WeeklyOperatingScheduleResponse(
        UUID tenantId,
        String timezone,
        boolean configured,
        List<OperatingDayScheduleDto> days) {

    public static WeeklyOperatingScheduleResponse from(
            OperatingConfigurationService.WeeklyScheduleResult result) {
        return new WeeklyOperatingScheduleResponse(
                result.tenantId(),
                result.timezone(),
                result.configured(),
                result.days().stream().map(OperatingDayScheduleDto::from).toList());
    }
}
