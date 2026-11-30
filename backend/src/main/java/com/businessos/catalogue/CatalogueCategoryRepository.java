package com.businessos.catalogue;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link CatalogueCategory} entities.
 */
public interface CatalogueCategoryRepository extends JpaRepository<CatalogueCategory, UUID> {

    Optional<CatalogueCategory> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CatalogueCategory c WHERE c.id = :id AND c.tenantId = :tenantId")
    Optional<CatalogueCategory> findByIdAndTenantIdForUpdate(
            @Param("id") UUID id, @Param("tenantId") UUID tenantId);

    List<CatalogueCategory> findAllByTenantIdOrderByNameAsc(UUID tenantId);

    List<CatalogueCategory> findAllByTenantIdAndStatusOrderByNameAsc(
            UUID tenantId, CatalogueCategoryStatus status);

    default List<CatalogueCategory> findAllByTenantIdAndOptionalStatus(
            UUID tenantId, CatalogueCategoryStatus status) {
        return status == null
                ? findAllByTenantIdOrderByNameAsc(tenantId)
                : findAllByTenantIdAndStatusOrderByNameAsc(tenantId, status);
    }

    @Query("""
            SELECT COUNT(c) > 0
            FROM CatalogueCategory c
            WHERE c.tenantId = :tenantId
              AND lower(c.name) = lower(:name)
            """)
    boolean existsByTenantIdAndNameIgnoreCase(
            @Param("tenantId") UUID tenantId, @Param("name") String name);

    @Query("""
            SELECT COUNT(c) > 0
            FROM CatalogueCategory c
            WHERE c.tenantId = :tenantId
              AND lower(c.name) = lower(:name)
              AND c.id <> :excludeId
            """)
    boolean existsByTenantIdAndNameIgnoreCaseExcludingId(
            @Param("tenantId") UUID tenantId,
            @Param("name") String name,
            @Param("excludeId") UUID excludeId);
}
