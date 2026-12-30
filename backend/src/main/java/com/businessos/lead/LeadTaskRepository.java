package com.businessos.lead;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadTaskRepository extends JpaRepository<LeadTask, UUID> {

    List<LeadTask> findAllByTenantIdAndDueDate(UUID tenantId, LocalDate dueDate);

    List<LeadTask> findAllByTenantIdAndMembershipIdAndDueDate(
            UUID tenantId, UUID membershipId, LocalDate dueDate);

    List<LeadTask> findAllByTenantIdAndMembershipIdAndState(
            UUID tenantId, UUID membershipId, TaskState state);

    List<LeadTask> findAllByLeadIdAndState(UUID leadId, TaskState state);

    List<LeadTask> findAllByTaskIdIn(Collection<UUID> taskIds);
}
