package com.businessos.sales;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OfferingRepository extends JpaRepository<Offering, UUID> {

    List<Offering> findAllByTenantIdOrderByName(UUID tenantId);

    Optional<Offering> findByIdAndTenantId(UUID id, UUID tenantId);
}
