package com.businessos.sales;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PromptTemplateRepository extends JpaRepository<PromptTemplate, UUID> {

    List<PromptTemplate> findAllByTenantIdOrderByName(UUID tenantId);

    Optional<PromptTemplate> findByIdAndTenantId(UUID id, UUID tenantId);
}
