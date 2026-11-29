package com.businessos.customer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped Spring Data JPA repository for {@link CustomerAddress} entities.
 */
public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, UUID> {

    Optional<CustomerAddress> findByIdAndTenantIdAndCustomerId(
            UUID id, UUID tenantId, UUID customerId);

    List<CustomerAddress> findAllByTenantIdAndCustomerIdOrderByIsPrimaryDescCreatedAtAsc(
            UUID tenantId, UUID customerId);

    Optional<CustomerAddress> findByTenantIdAndCustomerIdAndIsPrimaryTrue(
            UUID tenantId, UUID customerId);
}
