package com.businessos.sales;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayoutRepository extends JpaRepository<Payout, UUID> {

    List<Payout> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
