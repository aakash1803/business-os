package com.businessos.paypage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingPlanRepository extends JpaRepository<BillingPlan, UUID> {

    List<BillingPlan> findAllByTenantIdOrderByCreatedAt(UUID tenantId);

    Optional<BillingPlan> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByTenantIdAndServiceIdsContaining(UUID tenantId, UUID serviceId);
}
