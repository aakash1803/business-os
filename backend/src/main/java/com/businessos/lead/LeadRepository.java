package com.businessos.lead;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeadRepository extends JpaRepository<Lead, UUID> {

    /** {@code assignee} limits to one employee; {@code pool} limits to unassigned leads. */
    @Query("""
            SELECT l FROM Lead l
            WHERE l.tenantId = :tenantId
              AND (:assignee IS NULL OR l.assignedMembershipId = :assignee)
              AND (:pool = FALSE OR l.assignedMembershipId IS NULL)
              AND l.phone LIKE :phonePattern
            """)
    Page<Lead> search(
            @Param("tenantId") UUID tenantId,
            @Param("assignee") UUID assignee,
            @Param("pool") boolean pool,
            @Param("phonePattern") String phonePattern,
            Pageable pageable);

    @Query("SELECT l.phone FROM Lead l WHERE l.tenantId = :tenantId AND l.phone IN :phones")
    List<String> findExistingPhones(
            @Param("tenantId") UUID tenantId, @Param("phones") Collection<String> phones);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM Lead l WHERE l.tenantId = :tenantId AND l.id IN :ids ORDER BY l.id")
    List<Lead> findAllForUpdate(
            @Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    Optional<Lead> findFirstByTenantIdAndCustomerIdOrderByCreatedAt(UUID tenantId, UUID customerId);
}
