package com.businessos.order;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped Spring Data JPA repository for {@link SalesOrderItem} snapshot rows.
 */
public interface SalesOrderItemRepository extends JpaRepository<SalesOrderItem, UUID> {

    List<SalesOrderItem> findAllByTenantIdAndOrderIdOrderByLineNumberAsc(
            UUID tenantId, UUID orderId);

    List<SalesOrderItem> findAllByTenantIdAndOrderIdInOrderByOrderIdAscLineNumberAsc(
            UUID tenantId, Collection<UUID> orderIds);

    Optional<SalesOrderItem> findByIdAndTenantId(UUID id, UUID tenantId);
}
