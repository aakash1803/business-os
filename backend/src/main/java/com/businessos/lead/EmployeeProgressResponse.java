package com.businessos.lead;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** One employee's list for one day. */
public record EmployeeProgressResponse(
        LocalDate date, LocalDate today, String timezone, String name, List<Item> items) {

    /** The last call is the latest the employee recorded on that lead that day, if any. */
    public record Item(
            TaskKind kind,
            boolean done,
            LeadResponse lead,
            CallOutcome outcome,
            String note,
            Instant calledAt) {}
}
