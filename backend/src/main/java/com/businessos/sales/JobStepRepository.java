package com.businessos.sales;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobStepRepository extends JpaRepository<JobStep, UUID> {

    List<JobStep> findAllByTenantIdOrderByPosition(UUID tenantId);

    List<JobStep> findAllByJobIdOrderByPosition(UUID jobId);

    Optional<JobStep> findByIdAndTenantId(UUID id, UUID tenantId);
}
