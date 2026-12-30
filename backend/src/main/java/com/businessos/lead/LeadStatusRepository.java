package com.businessos.lead;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeadStatusRepository extends JpaRepository<LeadStatus, UUID> {

    List<LeadStatus> findAllByTenantIdOrderByPosition(UUID tenantId);

    Optional<LeadStatus> findByIdAndTenantId(UUID id, UUID tenantId);

    // Written out: a derived name would read "BuiltIn" as the "In" keyword.
    @Query("SELECT s FROM LeadStatus s WHERE s.tenantId = :tenantId AND s.builtIn = :builtIn")
    Optional<LeadStatus> findByTenantIdAndBuiltIn(
            @Param("tenantId") UUID tenantId, @Param("builtIn") BuiltInStatus builtIn);

    @Query("""
            SELECT COUNT(s) > 0 FROM LeadStatus s
            WHERE s.id = :id
              AND (EXISTS (SELECT l FROM Lead l WHERE l.status = s)
                   OR EXISTS (SELECT a FROM LeadActivity a WHERE a.status = s))
            """)
    boolean isUsed(@Param("id") UUID id);
}
