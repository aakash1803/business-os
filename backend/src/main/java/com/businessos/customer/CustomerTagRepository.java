package com.businessos.customer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Basic Spring Data JPA repository for {@link CustomerTag} entities.
 */
public interface CustomerTagRepository extends JpaRepository<CustomerTag, UUID> {
}
