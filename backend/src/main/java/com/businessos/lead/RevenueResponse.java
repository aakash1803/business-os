package com.businessos.lead;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Revenue for the chosen day and the calendar week (from Monday), month and year around it.
 * {@code payments} are the chosen day's.
 */
public record RevenueResponse(
        LocalDate date,
        LocalDate today,
        String timezone,
        Period day,
        Period week,
        Period month,
        Period year,
        List<Payment> payments) {

    /** The points are hours of the day, days of the week or month, or months of the year. */
    public record Period(BigDecimal total, List<Point> points) {}

    public record Point(String label, BigDecimal amount) {}

    public record Payment(
            UUID leadId, String phone, BigDecimal amount, String recordedBy, Instant at) {}
}
