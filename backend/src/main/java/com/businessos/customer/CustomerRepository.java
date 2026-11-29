package com.businessos.customer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Basic Spring Data JPA repository for {@link Customer} entities.
 */
public interface CustomerRepository extends JpaRepository<Customer, UUID> {
}
