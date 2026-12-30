package com.businessos.tenant;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffRoleRepository extends JpaRepository<StaffRole, UUID> {

    List<StaffRole> findAllByTenantIdOrderByName(UUID tenantId);

    Optional<StaffRole> findByIdAndTenantId(UUID id, UUID tenantId);

    List<StaffRole> findAllByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    boolean existsByTenantIdAndNameIgnoreCase(UUID tenantId, String name);

    /** Everything a member's roles grant between them. */
    @Query("""
            SELECT p FROM TenantMembership m JOIN m.roles r JOIN r.permissions p
            WHERE m.id = :membershipId
            """)
    List<Permission> findPermissionsOfMember(@Param("membershipId") UUID membershipId);

    @Query("SELECT COUNT(m) > 0 FROM TenantMembership m JOIN m.roles r WHERE r.id = :roleId")
    boolean isHeldByAMember(@Param("roleId") UUID roleId);

    @Query("""
            SELECT COUNT(i) > 0 FROM TenantInvitation i JOIN i.roles r
            WHERE r.id = :roleId AND i.status = com.businessos.tenant.TenantInvitationStatus.PENDING
              AND i.expiresAt > CURRENT_TIMESTAMP
            """)
    boolean isOnAnOpenInvitation(@Param("roleId") UUID roleId);

    @Query("SELECT COUNT(i) > 0 FROM TrainingItem i WHERE i.roleId = :roleId")
    boolean hasTraining(@Param("roleId") UUID roleId);
}
