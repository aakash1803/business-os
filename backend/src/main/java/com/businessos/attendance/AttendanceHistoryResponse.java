package com.businessos.attendance;

import java.time.LocalDate;
import java.util.List;

/** The signed-in person's own attendance for one month, latest day first. */
public record AttendanceHistoryResponse(
        String month, String currentMonth, String timezone, List<Day> days) {

    public record Day(LocalDate date, List<DailyAttendanceResponse.Session> sessions) {}
}
