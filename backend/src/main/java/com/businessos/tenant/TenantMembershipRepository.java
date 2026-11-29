package com.businessos.tenant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
