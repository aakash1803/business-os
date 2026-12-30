package com.businessos.lead;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A customer's lead and what has happened to it. Both are empty for a customer who is not a lead. */
public record LeadHistoryResponse(LeadResponse lead, List<Entry> history) {

    public record Entry(
            LeadActivityType type,
            String employee,
            String by,
            Instant at,
            CallOutcome outcome,
            LeadStatusView status,
            LocalDate followUpDate,
            String note,
            BigDecimal amount) {}
}
