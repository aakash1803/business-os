package com.businessos.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** The trends behind the dashboard. A part the user may not see is null. */
public record DashboardView(
        LocalDate today,
        Money money,
        Leads leads,
        /** Calls per day for the last twelve weeks: everyone's, or only the user's own. */
        List<DayCount> calls,
        List<Activity> recent) {

    /** Confirmed payments: the last 30 days and the 30 before them, one entry a day. */
    public record Money(List<Day> days, List<Share> byService) {}

    public record Day(LocalDate date, BigDecimal amount, int sales) {}

    public record Share(String name, BigDecimal amount) {}

    public record Leads(List<Stage> stages, long added, long addedBefore) {}

    public record Stage(String name, String category, long count) {}

    public record DayCount(LocalDate date, long count) {}

    public record Activity(String type, String phone, String text, String by, Instant at) {}
}
