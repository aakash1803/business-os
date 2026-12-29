package com.businessos.paypage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentAccountRepository extends JpaRepository<PaymentAccount, UUID> {

    List<PaymentAccount> findAllByTenantIdOrderByCreatedAt(UUID tenantId);

    Optional<PaymentAccount> findByIdAndTenantId(UUID id, UUID tenantId);
}
