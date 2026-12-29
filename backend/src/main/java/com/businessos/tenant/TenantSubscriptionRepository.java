package com.businessos.tenant;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, UUID> {

    @Query("""
            SELECT DISTINCT s.tenantId FROM TenantSubscription s
            WHERE s.tenantId IN :tenantIds AND (s.expiresAt IS NULL OR s.expiresAt > :now)
            """)
    Set<UUID> findSubscribedTenantIds(
            @Param("tenantIds") Collection<UUID> tenantIds, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM TenantSubscription s
            WHERE s.userId = :userId AND s.tenantId IS NULL
              AND (s.expiresAt IS NULL OR s.expiresAt > :now)
            """)
    Optional<TenantSubscription> findUnusedForUpdate(
            @Param("userId") UUID userId, @Param("now") Instant now);

    boolean existsByUserIdAndTenantIdIsNull(UUID userId);

    boolean existsByUserIdAndReferralCode(UUID userId, String referralCode);

    long countByReferralCode(String referralCode);
}
