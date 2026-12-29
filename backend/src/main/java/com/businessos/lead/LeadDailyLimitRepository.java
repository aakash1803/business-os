package com.businessos.lead;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadDailyLimitRepository extends JpaRepository<LeadDailyLimit, UUID> {

    List<LeadDailyLimit> findAllByTenantId(UUID tenantId);
}
