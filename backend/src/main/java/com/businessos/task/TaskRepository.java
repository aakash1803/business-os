package com.businessos.task;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    Optional<Task> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Task> findAllByTenantIdAndStatusAndIncentiveIsNotNullAndIncentiveStateIsNullOrderByDueDate(
            UUID tenantId, TaskStatus status);

    List<Task> findAllByTenantIdAndMembershipIdAndDueDateOrderByPosition(
            UUID tenantId, UUID membershipId, LocalDate dueDate);

    /** For finding what is left over from earlier days. */
    List<Task> findAllByTenantIdAndMembershipIdAndStatusAndDueDateBeforeOrderByDueDateAscPositionAsc(
            UUID tenantId, UUID membershipId, TaskStatus status, LocalDate date);

    List<Task> findAllByTenantIdAndMembershipIdAndStatus(
            UUID tenantId, UUID membershipId, TaskStatus status);

    Optional<Task> findFirstByTenantIdAndMembershipIdAndKindAndStatusNotAndDueDateBeforeOrderByDueDateDesc(
            UUID tenantId, UUID membershipId, WorkKind kind, TaskStatus status, LocalDate date);
}
