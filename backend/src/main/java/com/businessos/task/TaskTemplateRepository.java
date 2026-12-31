package com.businessos.task;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskTemplateRepository extends JpaRepository<TaskTemplate, UUID> {

    List<TaskTemplate> findAllByTenantIdOrderByPositionAscTitleAsc(UUID tenantId);

    Optional<TaskTemplate> findByIdAndTenantId(UUID id, UUID tenantId);
}
