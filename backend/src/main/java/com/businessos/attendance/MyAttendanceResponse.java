package com.businessos.attendance;

import java.time.Instant;

/** The signed-in person's current day. Both times are null until they check in. */
public record MyAttendanceResponse(Instant checkInAt, Instant checkOutAt, String timezone) {}
