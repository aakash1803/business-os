package com.businessos.customer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Basic Spring Data JPA repository for {@link CustomerTagMapping} entities.
 */
public interface CustomerTagMappingRepository extends JpaRepository<CustomerTagMapping, UUID> {
}
