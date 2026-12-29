package com.businessos.lead;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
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
              AND (:review = FALSE OR l.needsReview = TRUE)
            """)
    Page<Lead> search(
            @Param("tenantId") UUID tenantId,
            @Param("assignee") UUID assignee,
            @Param("pool") boolean pool,
            @Param("phonePattern") String phonePattern,
            @Param("review") boolean review,
            Pageable pageable);

    @Query("SELECT l.phone FROM Lead l WHERE l.tenantId = :tenantId AND l.phone IN :phones")
    List<String> findExistingPhones(
            @Param("tenantId") UUID tenantId, @Param("phones") Collection<String> phones);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM Lead l WHERE l.tenantId = :tenantId AND l.id IN :ids ORDER BY l.id")
    List<Lead> findAllForUpdate(
            @Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    List<Lead> findAllByTenantIdAndCustomerIdIn(UUID tenantId, Collection<UUID> customerIds);

    Optional<Lead> findByTenantIdAndPhone(UUID tenantId, String phone);

    Optional<Lead> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Open leads of one employee. */
    @Query("""
            SELECT l FROM Lead l
            WHERE l.tenantId = :tenantId AND l.assignedMembershipId = :membershipId
              AND l.needsReview = FALSE AND l.status IN :open
            ORDER BY l.nextFollowUpDate, l.createdAt, l.id
            """)
    List<Lead> findOpenAssigned(
            @Param("tenantId") UUID tenantId,
            @Param("membershipId") UUID membershipId,
            @Param("open") Collection<LeadStatus> open);

    /** Assigned open leads whose follow-up date has passed. */
    @Query("""
            SELECT l FROM Lead l
            WHERE l.tenantId = :tenantId AND l.assignedMembershipId IS NOT NULL
              AND l.needsReview = FALSE AND l.status IN :open
              AND l.nextFollowUpDate < :date
            """)
    List<Lead> findOverdue(
            @Param("tenantId") UUID tenantId,
            @Param("open") Collection<LeadStatus> open,
            @Param("date") LocalDate date);

    /** Unassigned leads that may be handed out on {@code date}, oldest first. */
    @Query("""
            SELECT l FROM Lead l
            WHERE l.tenantId = :tenantId AND l.assignedMembershipId IS NULL
              AND l.needsReview = FALSE AND l.status IN :open
              AND (l.nextFollowUpDate IS NULL OR l.nextFollowUpDate <= :date)
            ORDER BY l.createdAt, l.id
            """)
    List<Lead> findPool(
            @Param("tenantId") UUID tenantId,
            @Param("open") Collection<LeadStatus> open,
            @Param("date") LocalDate date,
            Pageable limit);

    @Query("""
            SELECT COUNT(l) FROM Lead l
            WHERE l.tenantId = :tenantId AND l.assignedMembershipId IS NULL
              AND l.needsReview = FALSE AND l.status IN :open
              AND (l.nextFollowUpDate IS NULL OR l.nextFollowUpDate <= :date)
            """)
    long countPool(
            @Param("tenantId") UUID tenantId,
            @Param("open") Collection<LeadStatus> open,
            @Param("date") LocalDate date);

    Optional<Lead> findFirstByTenantIdAndCustomerIdOrderByCreatedAt(UUID tenantId, UUID customerId);
}
