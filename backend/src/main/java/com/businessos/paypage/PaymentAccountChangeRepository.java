package com.businessos.paypage;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentAccountChangeRepository extends JpaRepository<PaymentAccountChange, UUID> {

    List<PaymentAccountChange> findTop20ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
