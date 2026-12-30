package com.businessos.lead;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LeadResponse(
        UUID id,
        String phone,
        LeadSource source,
        LeadStatusView status,
        UUID assignedMembershipId,
        // Null while the lead is in the pool.
        String assignedTo,
        UUID customerId,
        LocalDate nextFollowUpDate,
        int unansweredAttempts,
        boolean needsReview,
        Instant createdAt) {}
