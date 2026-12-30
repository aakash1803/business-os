package com.businessos.lead;

import java.time.LocalDate;
import java.util.List;

/** The signed-in employee's list for today, follow-ups first. */
public record TodayResponse(LocalDate date, int total, int done, List<Item> items) {

    public record Item(
            TaskKind kind,
            TaskState state,
            LeadResponse lead,
            CallOutcome lastOutcome,
            String lastNote) {}
}
