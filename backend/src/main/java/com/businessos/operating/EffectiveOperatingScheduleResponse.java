package com.businessos.operating;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Resolved operating schedule response for a specific tenant-local calendar date.
 */
public record EffectiveOperatingScheduleResponse(
        UUID tenantId,
        LocalDate date,
        DayOfWeek dayOfWeek,
        String timezone,
        boolean open,
        OperatingConfigurationService.EffectiveResolutionSource source,
        String reason,
        List<OperatingShiftDto> shifts) {

    public static EffectiveOperatingScheduleResponse from(
            OperatingConfigurationService.EffectiveScheduleResult result) {
        return new EffectiveOperatingScheduleResponse(
                result.tenantId(),
                result.date(),
                result.dayOfWeek(),
                result.timezone(),
                result.open(),
                result.source(),
                result.reason(),
                result.shifts().stream().map(OperatingShiftDto::from).toList());
    }
}
