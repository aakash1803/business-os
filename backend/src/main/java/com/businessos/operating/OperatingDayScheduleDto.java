package com.businessos.operating;

import java.time.DayOfWeek;
import java.util.List;

/**
 * Weekly schedule entry for a single day of the week exposed by REST endpoints.
 */
public record OperatingDayScheduleDto(
        DayOfWeek dayOfWeek,
        boolean workingDay,
        List<OperatingShiftDto> shifts) {

    public static OperatingDayScheduleDto from(OperatingConfigurationService.DayScheduleResult day) {
        return new OperatingDayScheduleDto(
                day.dayOfWeek(),
                day.workingDay(),
                day.shifts().stream().map(OperatingShiftDto::from).toList());
    }
}
