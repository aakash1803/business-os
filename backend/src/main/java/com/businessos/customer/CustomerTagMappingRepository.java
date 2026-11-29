package com.businessos.customer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link CustomerTagMapping} entities.
 */
public interface CustomerTagMappingRepository extends JpaRepository<CustomerTagMapping, UUID> {

    Optional<CustomerTagMapping> findByTenantIdAndCustomerIdAndTagId(
            UUID tenantId, UUID customerId, UUID tagId);

    boolean existsByTenantIdAndCustomerIdAndTagId(UUID tenantId, UUID customerId, UUID tagId);

    @Query("""
            SELECT m.tag
            FROM CustomerTagMapping m
            WHERE m.tenantId = :tenantId
              AND m.customerId = :customerId
            ORDER BY m.tag.name ASC
            """)
    List<CustomerTag> findAssignedTagsByTenantIdAndCustomerId(
            @Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM CustomerTagMapping m
            WHERE m.tenantId = :tenantId
              AND m.tagId = :tagId
            """)
    void deleteAllByTenantIdAndTagId(
            @Param("tenantId") UUID tenantId, @Param("tagId") UUID tagId);
}
