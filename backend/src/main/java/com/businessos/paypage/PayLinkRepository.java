package com.businessos.paypage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayLinkRepository extends JpaRepository<PayLink, UUID> {

    List<PayLink> findAllByTenantId(UUID tenantId);

    Optional<PayLink> findByMembershipId(UUID membershipId);

    Optional<PayLink> findByToken(String token);

    boolean existsByAccountId(UUID accountId);
}
