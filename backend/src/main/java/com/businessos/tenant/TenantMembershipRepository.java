package com.businessos.tenant;

import org.springframework.data.jpa.repository.Modifying;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link TenantMembership} queries scoped by tenant and/or user.
 */
public interface TenantMembershipRepository extends JpaRepository<TenantMembership, UUID> {

    Optional<TenantMembership> findByTenantIdAndUserId(UUID tenantId, UUID userId);

    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);

    List<TenantMembership> findAllByUserId(UUID userId);

    List<TenantMembership> findAllByTenantId(UUID tenantId);

    Optional<TenantMembership> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tm FROM TenantMembership tm WHERE tm.id = :id AND tm.tenantId = :tenantId")
    Optional<TenantMembership> findByIdAndTenantIdForUpdate(
            @Param("id") UUID id, @Param("tenantId") UUID tenantId);

    long countByTenantIdAndRoleAndStatus(
            UUID tenantId, TenantRole role, TenantMembershipStatus status);

    @Query("""
            SELECT tm
            FROM TenantMembership tm
            JOIN FETCH tm.user u
            WHERE tm.tenantId = :tenantId
            ORDER BY lower(u.email) ASC, tm.createdAt ASC
            """)
    List<TenantMembership> findAllWithUserByTenantId(@Param("tenantId") UUID tenantId);

    @Query("""
            SELECT tm
            FROM TenantMembership tm
            JOIN FETCH tm.user u
            WHERE tm.tenantId = :tenantId
              AND tm.status = :status
            ORDER BY lower(u.email) ASC, tm.createdAt ASC
            """)
    List<TenantMembership> findAllWithUserByTenantIdAndStatus(
            @Param("tenantId") UUID tenantId, @Param("status") TenantMembershipStatus status);

    default List<TenantMembership> findAllWithUserByTenantIdAndOptionalStatus(
            UUID tenantId, TenantMembershipStatus status) {
        return status == null
                ? findAllWithUserByTenantId(tenantId)
                : findAllWithUserByTenantIdAndStatus(tenantId, status);
    }

    @Query("""
            SELECT COUNT(tm) > 0
            FROM TenantMembership tm
            JOIN tm.user u
            WHERE tm.tenantId = :tenantId
              AND tm.status = :status
              AND lower(u.email) = :normalizedEmail
            """)
    boolean existsByTenantIdAndStatusAndNormalizedEmail(
            @Param("tenantId") UUID tenantId,
            @Param("status") TenantMembershipStatus status,
            @Param("normalizedEmail") String normalizedEmail);

    @Query("""
            SELECT tm
            FROM TenantMembership tm
            JOIN FETCH tm.tenant t
            WHERE tm.userId = :userId
              AND tm.status = :membershipStatus
              AND t.status = :tenantStatus
            ORDER BY t.name ASC
            """)
    List<TenantMembership> findAllByUserIdAndStatusAndTenantStatus(
            @Param("userId") UUID userId,
            @Param("membershipStatus") TenantMembershipStatus membershipStatus,
            @Param("tenantStatus") TenantStatus tenantStatus);

    @Modifying
    @Query("UPDATE TenantMembership m SET m.onboardingPending = true WHERE m.tenantId = :tenantId")
    void requireOnboardingOfAll(@Param("tenantId") UUID tenantId);

    /** Lead work stays closed to an employee while this is true. */
    @Query("""
            SELECT COUNT(i) > 0 FROM TrainingItem i
            WHERE i.required = true
              AND i.roleId IN (SELECT r.id FROM TenantMembership m JOIN m.roles r WHERE m.id = :id)
              AND NOT EXISTS (SELECT p FROM TrainingProgress p
                              WHERE p.itemId = i.id AND p.membershipId = :id)
            """)
    boolean hasRequiredTrainingLeft(@Param("id") UUID membershipId);
}
