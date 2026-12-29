package com.businessos.attendance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Every employee's attendance on one day. */
public record DailyAttendanceResponse(
        LocalDate date, LocalDate today, String timezone, List<Entry> entries) {

    /** One employee's sessions for the day, earliest first. */
    public record Entry(UUID membershipId, String name, String email, List<Session> sessions) {}

    public record Session(Instant checkInAt, Instant checkOutAt) {}
}
