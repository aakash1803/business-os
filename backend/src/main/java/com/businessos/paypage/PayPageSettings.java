package com.businessos.paypage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Everything the owner sets up. */
public record PayPageSettings(
        List<Account> accounts,
        List<PlanView> plans,
        List<Employee> employees,
        List<Change> changes) {

    public record Account(UUID id, String label, String payeeName, String upiId) {}

    public record Employee(UUID membershipId, String name, UUID accountId, String token) {}

    public record Change(String description, String by, Instant at) {}
}
