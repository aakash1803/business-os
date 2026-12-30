package com.businessos.tenant;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingProgressRepository extends JpaRepository<TrainingProgress, UUID> {

    List<TrainingProgress> findAllByMembershipId(UUID membershipId);

    List<TrainingProgress> findAllByTenantId(UUID tenantId);
}
