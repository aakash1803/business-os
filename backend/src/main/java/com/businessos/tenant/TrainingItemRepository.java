package com.businessos.tenant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingItemRepository extends JpaRepository<TrainingItem, UUID> {

    List<TrainingItem> findAllByTenantIdOrderByPosition(UUID tenantId);

    List<TrainingItem> findAllByRoleIdOrderByPosition(UUID roleId);

    Optional<TrainingItem> findByIdAndTenantId(UUID id, UUID tenantId);
}
