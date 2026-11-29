package com.businessos.customer;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Basic Spring Data JPA repository for {@link CustomerNote} entities.
 */
public interface CustomerNoteRepository extends JpaRepository<CustomerNote, UUID> {
}
