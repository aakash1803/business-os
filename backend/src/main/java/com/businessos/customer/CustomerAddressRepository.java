package com.businessos.customer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Basic Spring Data JPA repository for {@link CustomerAddress} entities.
 */
public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, UUID> {
}
