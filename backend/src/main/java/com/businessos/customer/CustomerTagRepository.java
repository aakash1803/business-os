package com.businessos.customer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link CustomerTag} entities.
 */
public interface CustomerTagRepository extends JpaRepository<CustomerTag, UUID> {

    Optional<CustomerTag> findByIdAndTenantId(UUID id, UUID tenantId);

    List<CustomerTag> findAllByTenantIdOrderByNameAsc(UUID tenantId);

    @Query("""
            SELECT t
            FROM CustomerTag t
            WHERE t.tenantId = :tenantId
              AND LOWER(t.name) = LOWER(:name)
            """)
    Optional<CustomerTag> findByTenantIdAndNameIgnoreCase(
            @Param("tenantId") UUID tenantId, @Param("name") String name);
}
