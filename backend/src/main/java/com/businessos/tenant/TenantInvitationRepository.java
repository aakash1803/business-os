package com.businessos.tenant;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for {@link TenantInvitation} queries and lifecycle lookups.
 */
public interface TenantInvitationRepository extends JpaRepository<TenantInvitation, UUID> {

    Optional<TenantInvitation> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ti FROM TenantInvitation ti WHERE ti.id = :id AND ti.tenantId = :tenantId")
    Optional<TenantInvitation> findByIdAndTenantIdForUpdate(
            @Param("id") UUID id, @Param("tenantId") UUID tenantId);

    Optional<TenantInvitation> findByTokenHash(String tokenHash);

    // Accepting needs the tenant ID before it can lock. Loading only the ID keeps the entity out
    // of the persistence context, so the locked read that follows sees the current status.
    @Query("SELECT ti.tenantId FROM TenantInvitation ti WHERE ti.tokenHash = :tokenHash")
    Optional<UUID> findTenantIdByTokenHash(@Param("tokenHash") String tokenHash);

    @Query("SELECT ti.tenantId FROM TenantInvitation ti WHERE ti.id = :id AND ti.email = :email")
    Optional<UUID> findTenantIdByIdAndEmail(@Param("id") UUID id, @Param("email") String email);

    List<TenantInvitation> findAllByEmailAndStatusAndExpiresAtAfterOrderByCreatedAtDesc(
            String email, TenantInvitationStatus status, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ti FROM TenantInvitation ti WHERE ti.tokenHash = :tokenHash")
    Optional<TenantInvitation> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    List<TenantInvitation> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<TenantInvitation> findAllByTenantIdAndStatusOrderByCreatedAtDesc(
            UUID tenantId, TenantInvitationStatus status);

    default List<TenantInvitation> findAllByTenantIdAndOptionalStatus(
            UUID tenantId, TenantInvitationStatus status) {
        return status == null
                ? findAllByTenantIdOrderByCreatedAtDesc(tenantId)
                : findAllByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status);
    }

    Optional<TenantInvitation> findByTenantIdAndEmailAndStatus(
            UUID tenantId, String email, TenantInvitationStatus status);

    default Optional<TenantInvitation> findPendingByTenantIdAndEmail(
            UUID tenantId, String normalizedEmail) {
        return findByTenantIdAndEmailAndStatus(
                tenantId, normalizedEmail, TenantInvitationStatus.PENDING);
    }

    List<TenantInvitation> findAllByTenantIdAndStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
            UUID tenantId, TenantInvitationStatus status, Instant cutoff);

    default List<TenantInvitation> findExpiredPendingByTenantId(UUID tenantId, Instant now) {
        return findAllByTenantIdAndStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
                tenantId, TenantInvitationStatus.PENDING, now);
    }
}
