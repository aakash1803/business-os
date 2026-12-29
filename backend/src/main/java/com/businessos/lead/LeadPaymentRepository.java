package com.businessos.lead;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadPaymentRepository extends JpaRepository<LeadPayment, UUID> {

    List<LeadPayment> findAllByTenantIdAndPaidOnBetweenOrderByCreatedAt(
            UUID tenantId, LocalDate from, LocalDate to);
}
