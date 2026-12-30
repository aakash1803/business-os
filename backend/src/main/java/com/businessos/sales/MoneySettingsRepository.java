package com.businessos.sales;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MoneySettingsRepository extends JpaRepository<MoneySettings, UUID> {

    Optional<MoneySettings> findByTenantId(UUID tenantId);
}
