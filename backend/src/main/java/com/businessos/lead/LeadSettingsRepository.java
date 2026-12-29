package com.businessos.lead;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LeadSettingsRepository extends JpaRepository<LeadSettings, UUID> {

    Optional<LeadSettings> findByTenantId(UUID tenantId);

    @Query("SELECT DISTINCT l.tenantId FROM Lead l")
    List<UUID> findTenantsWithLeads();
}
