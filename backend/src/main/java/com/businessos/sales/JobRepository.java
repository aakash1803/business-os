package com.businessos.sales;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRepository extends JpaRepository<Job, UUID> {

    List<Job> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<Job> findAllByPaymentIdIn(Collection<UUID> paymentIds);

    Optional<Job> findByLeadIdAndPaymentIdIsNullAndStatusNot(UUID leadId, JobStatus status);

    /** The one unpaid card a lead may have. */
    default Optional<Job> findOpenUnpaid(UUID leadId) {
        return findByLeadIdAndPaymentIdIsNullAndStatusNot(leadId, JobStatus.CANCELLED);
    }

    Optional<Job> findFirstByTenantIdAndLeadIdOrderByCreatedAtDesc(UUID tenantId, UUID leadId);

    List<Job> findAllByTenantIdAndPaymentIdIsNull(UUID tenantId);
}
