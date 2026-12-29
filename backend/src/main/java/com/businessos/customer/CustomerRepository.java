package com.businessos.customer;

import java.util.List;
import java.util.Collection;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link Customer} entities.
 */
public interface CustomerRepository
        extends JpaRepository<Customer, UUID>, JpaSpecificationExecutor<Customer> {

    Optional<Customer> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Customer c WHERE c.id = :id AND c.tenantId = :tenantId")
    Optional<Customer> findByIdAndTenantIdForUpdate(
            @Param("id") UUID id, @Param("tenantId") UUID tenantId);

    /** Customers whose number ends in one of these digits, however it was typed. Oldest first. */
    @Query(value = """
            SELECT * FROM customer
            WHERE tenant_id = :tenantId
              AND phone IS NOT NULL
              AND right(regexp_replace(phone, '[^0-9]', '', 'g'), 10) IN (:digits)
            ORDER BY created_at, id
            """, nativeQuery = true)
    List<Customer> findAllByPhoneDigits(
            @Param("tenantId") UUID tenantId, @Param("digits") Collection<String> digits);
}
