package com.businessos.sales;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncentiveRepository extends JpaRepository<Incentive, UUID> {

    List<Incentive> findAllByTenantId(UUID tenantId);

    List<Incentive> findAllByTenantIdAndMembershipId(UUID tenantId, UUID membershipId);
}
