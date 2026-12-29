package com.businessos.lead;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every employee's work on one day. */
public record TeamProgressResponse(
        LocalDate date, LocalDate today, String timezone, List<Row> employees) {

    /**
     * {@code assigned}, {@code done} and {@code pending} count leads on the day's list; {@code calls}
     * counts the calls recorded. {@code overdue} is as of now, so it is null for past days.
     */
    public record Row(
            UUID membershipId,
            String name,
            Instant checkInAt,
            Instant checkOutAt,
            int assigned,
            int done,
            int pending,
            Integer overdue,
            int converted,
            int calls,
            Map<CallOutcome, Long> outcomes) {}
}
