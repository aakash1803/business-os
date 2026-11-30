package com.businessos.catalogue;

import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped Spring Data JPA repository for {@link CatalogueItem} entities.
 */
public interface CatalogueItemRepository
        extends JpaRepository<CatalogueItem, UUID>, JpaSpecificationExecutor<CatalogueItem> {

    Optional<CatalogueItem> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM CatalogueItem i WHERE i.id = :id AND i.tenantId = :tenantId")
    Optional<CatalogueItem> findByIdAndTenantIdForUpdate(
            @Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @Query("""
            SELECT COUNT(i) > 0
            FROM CatalogueItem i
            WHERE i.tenantId = :tenantId
              AND i.sku IS NOT NULL
              AND lower(i.sku) = lower(:sku)
            """)
    boolean existsByTenantIdAndSkuIgnoreCase(
            @Param("tenantId") UUID tenantId, @Param("sku") String sku);

    @Query("""
            SELECT COUNT(i) > 0
            FROM CatalogueItem i
            WHERE i.tenantId = :tenantId
              AND i.sku IS NOT NULL
              AND lower(i.sku) = lower(:sku)
              AND i.id <> :excludeId
            """)
    boolean existsByTenantIdAndSkuIgnoreCaseExcludingId(
            @Param("tenantId") UUID tenantId,
            @Param("sku") String sku,
            @Param("excludeId") UUID excludeId);

    default Page<CatalogueItem> searchByTenantId(
            UUID tenantId,
            String searchQuery,
            CatalogueItemType itemType,
            UUID categoryId,
            CatalogueItemStatus status,
            Boolean available,
            Pageable pageable) {
        UUID requiredTenantId = Objects.requireNonNull(tenantId, "tenantId must not be null");
        Specification<CatalogueItem> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), requiredTenantId));

            if (itemType != null) {
                predicates.add(cb.equal(root.get("itemType"), itemType));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("categoryId"), categoryId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (available != null) {
                predicates.add(cb.equal(root.get("available"), available));
            }
            if (searchQuery != null && !searchQuery.trim().isEmpty()) {
                String pattern = "%" + searchQuery.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("sku"), "")), pattern)));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(spec, pageable);
    }
}
