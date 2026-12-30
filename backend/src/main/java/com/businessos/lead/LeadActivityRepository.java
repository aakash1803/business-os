package com.businessos.lead;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadActivityRepository extends JpaRepository<LeadActivity, UUID> {

    List<LeadActivity> findAllByLeadIdOrderByCreatedAtDesc(UUID leadId);

    List<LeadActivity> findAllByLeadIdInOrderByCreatedAt(Collection<UUID> leadIds);

    /** Activity of one type from {@code from} up to but not including {@code to}, oldest first. */
    List<LeadActivity> findAllByTenantIdAndTypeAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAt(
            UUID tenantId, LeadActivityType type, Instant from, Instant to);
}
