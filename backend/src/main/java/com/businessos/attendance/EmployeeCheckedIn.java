package com.businessos.attendance;

import java.time.LocalDate;
import java.util.UUID;

/** Published on every check-in, inside the same transaction. */
public record EmployeeCheckedIn(UUID tenantId, UUID membershipId, LocalDate date) {}
