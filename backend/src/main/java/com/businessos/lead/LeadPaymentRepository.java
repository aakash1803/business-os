package com.businessos.lead;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadPaymentRepository extends JpaRepository<LeadPayment, UUID> {

    List<LeadPayment> findAllByTenantIdAndPaidOnBetweenOrderByCreatedAt(
            UUID tenantId, LocalDate from, LocalDate to);

    Optional<LeadPayment> findByIdAndTenantId(UUID id, UUID tenantId);

    List<LeadPayment> findAllByTenantIdAndStatusOrderByCreatedAt(UUID tenantId, PaymentStatus status);

    List<LeadPayment> findTop30ByTenantIdAndStatusNotOrderByDecidedAtDescCreatedAtDesc(
            UUID tenantId, PaymentStatus status);

    List<LeadPayment> findAllByLeadId(UUID leadId);
}
