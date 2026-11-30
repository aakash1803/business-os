package com.businessos.operating;

import java.time.LocalTime;
import java.util.UUID;

/**
 * Operating shift time window exposed by REST endpoints.
 */
public record OperatingShiftDto(
        UUID id,
        int shiftIndex,
        String label,
        LocalTime openTime,
        LocalTime closeTime) {

    public static OperatingShiftDto from(OperatingConfigurationService.ShiftResult shift) {
        return new OperatingShiftDto(
                shift.id(),
                shift.shiftIndex(),
                shift.label(),
                shift.openTime(),
                shift.closeTime());
    }
}
