package com.businessos.customer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped Spring Data JPA repository for {@link CustomerNote} entities.
 */
public interface CustomerNoteRepository extends JpaRepository<CustomerNote, UUID> {

    Optional<CustomerNote> findByIdAndTenantIdAndCustomerId(
            UUID id, UUID tenantId, UUID customerId);

    List<CustomerNote> findAllByTenantIdAndCustomerIdOrderByCreatedAtDesc(
            UUID tenantId, UUID customerId);
}
