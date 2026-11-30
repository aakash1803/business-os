package com.businessos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.catalogue.CatalogueItemType;
import com.businessos.common.BaseEntity;
import com.businessos.common.TenantBaseEntity;
import com.businessos.customer.CustomerType;
import com.businessos.tenant.BusinessCapability;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.springframework.data.jpa.repository.Lock;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.UUID;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.PersistentClass;
import org.junit.jupiter.api.Test;

class OrderModelTests {

    @Test
    void orderEntitiesExtendTenantBaseEntityAndMapExpectedTablesAndPrecision()
            throws NoSuchFieldException, NoSuchMethodException {
        assertThat(TenantBaseEntity.class).isAssignableFrom(SalesOrder.class);
        assertThat(BaseEntity.class).isAssignableFrom(SalesOrder.class);
        assertThat(TenantBaseEntity.class).isAssignableFrom(SalesOrderItem.class);
        assertThat(BaseEntity.class).isAssignableFrom(SalesOrderItem.class);
        assertThat(BusinessCapability.values())
                .containsExactlyInAnyOrder(
                        BusinessCapability.CATALOGUE, BusinessCapability.ORDERS);

        Table counterTable = TenantOrderCounter.class.getAnnotation(Table.class);
        assertThat(counterTable.name()).isEqualTo("tenant_order_counter");

        Table orderTable = SalesOrder.class.getAnnotation(Table.class);
        assertThat(orderTable.name()).isEqualTo("sales_order");
        assertThat(Arrays.stream(orderTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactlyInAnyOrder(
                        "uk_sales_order_tenant_id_id",
                        "uk_sales_order_tenant_id_currency",
                        "uk_sales_order_tenant_order_number");
        assertThat(Arrays.stream(orderTable.indexes()).map(Index::name).toList())
                .containsExactlyInAnyOrder(
                        "idx_sales_order_tenant_created",
                        "idx_sales_order_tenant_status_created",
                        "idx_sales_order_tenant_customer");

        Column totalCol = SalesOrder.class.getDeclaredField("totalAmount").getAnnotation(Column.class);
        assertThat(totalCol.name()).isEqualTo("total_amount");
        assertThat(totalCol.precision()).isEqualTo(20);
        assertThat(totalCol.scale()).isEqualTo(3);

        Enumerated statusEnum = SalesOrder.class.getDeclaredField("status").getAnnotation(Enumerated.class);
        assertThat(statusEnum.value()).isEqualTo(EnumType.STRING);

        Table itemTable = SalesOrderItem.class.getAnnotation(Table.class);
        assertThat(itemTable.name()).isEqualTo("sales_order_item");
        assertThat(Arrays.stream(itemTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactly("uk_sales_order_item_line");
        assertThat(Arrays.stream(itemTable.indexes()).map(Index::name).toList())
                .containsExactlyInAnyOrder(
                        "idx_sales_order_item_tenant_order",
                        "idx_sales_order_item_tenant_catalogue");

        Column unitPriceCol =
                SalesOrderItem.class.getDeclaredField("unitPrice").getAnnotation(Column.class);
        assertThat(unitPriceCol.precision()).isEqualTo(13);
        assertThat(unitPriceCol.scale()).isEqualTo(3);

        Column lineTotalCol =
                SalesOrderItem.class.getDeclaredField("lineTotal").getAnnotation(Column.class);
        assertThat(lineTotalCol.precision()).isEqualTo(18);
        assertThat(lineTotalCol.scale()).isEqualTo(3);

        // Verify pessimistic write lock annotations on repository methods
        Lock orderLock = SalesOrderRepository.class
                .getMethod("findByIdAndTenantIdForUpdate", UUID.class, UUID.class)
                .getAnnotation(Lock.class);
        assertThat(orderLock).isNotNull();
        assertThat(orderLock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

        Lock counterLock = TenantOrderCounterRepository.class
                .getMethod("findByTenantIdForUpdate", UUID.class)
                .getAnnotation(Lock.class);
        assertThat(counterLock).isNotNull();
        assertThat(counterLock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void enforcesCounterOrderLifecycleAndProductServiceSnapshotInvariants() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        TenantOrderCounter counter = new TenantOrderCounter(tenantId);
        assertThat(counter.getNextNumber()).isEqualTo(1L);
        assertThat(counter.allocateNextNumber()).isEqualTo(1L);
        assertThat(counter.allocateNextNumber()).isEqualTo(2L);
        assertThat(counter.getNextNumber()).isEqualTo(3L);
        assertThatThrownBy(() -> counter.setNextNumber(0L))
                .isInstanceOf(IllegalArgumentException.class);

        SalesOrder order = new SalesOrder(
                tenantId,
                "  ORD-000001  ",
                customerId,
                "  Acme Spa  ",
                CustomerType.ORGANIZATION,
                OrderStatus.PENDING,
                "kwd",
                new BigDecimal("12.500"));
        assertThat(order.getOrderNumber()).isEqualTo("ORD-000001");
        assertThat(order.getCustomerNameSnapshot()).isEqualTo("Acme Spa");
        assertThat(order.getCurrencyCode()).isEqualTo("KWD");
        order.setNotes("   ");
        assertThat(order.getNotes()).isNull();

        assertThatThrownBy(() -> order.setTotalAmount(new BigDecimal("-0.001")))
                .isInstanceOf(IllegalArgumentException.class);

        SalesOrderItem productLine = new SalesOrderItem(
                tenantId,
                orderId,
                1,
                UUID.randomUUID(),
                CatalogueItemType.PRODUCT,
                "  Hair Oil  ",
                "  Cold pressed  ",
                "  OIL-01  ",
                "bottle",
                null,
                new BigDecimal("1.255"),
                "kwd",
                3);
        assertThat(productLine.getItemName()).isEqualTo("Hair Oil");
        assertThat(productLine.getSku()).isEqualTo("OIL-01");
        assertThat(productLine.getCurrencyCode()).isEqualTo("KWD");
        assertThat(productLine.getLineTotal()).isEqualByComparingTo("3.765");

        SalesOrderItem serviceLine = new SalesOrderItem(
                tenantId,
                orderId,
                2,
                UUID.randomUUID(),
                CatalogueItemType.SERVICE,
                "Cut & Style",
                null,
                null,
                "session",
                45,
                new BigDecimal("500"),
                "JPY",
                2);
        assertThat(serviceLine.getDurationMinutes()).isEqualTo(45);
        assertThat(serviceLine.getLineTotal()).isEqualByComparingTo("1000");

        assertThatThrownBy(() -> new SalesOrderItem(
                tenantId, orderId, 3, UUID.randomUUID(), CatalogueItemType.PRODUCT,
                "Bad Product", null, "SKU-1", null, 30, BigDecimal.TEN, "USD", 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SalesOrderItem(
                tenantId, orderId, 3, UUID.randomUUID(), CatalogueItemType.SERVICE,
                "Bad Service", null, "BAD-SKU", null, 30, BigDecimal.TEN, "USD", 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SalesOrderItem(
                tenantId, orderId, 3, UUID.randomUUID(), CatalogueItemType.SERVICE,
                "Zero Qty", null, null, null, 30, BigDecimal.TEN, "USD", 0))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.COMPLETED)).isTrue();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.PENDING)).isFalse();
        assertThat(OrderStatus.COMPLETED.isTerminal()).isTrue();
        assertThat(OrderStatus.COMPLETED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.CANCELLED.isTerminal()).isTrue();
        assertThat(OrderStatus.CANCELLED.canTransitionTo(OrderStatus.CONFIRMED)).isFalse();
    }

    @Test
    void hibernateMetadataBuildsCleanlyWithTenantBaseEntity() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BaseEntity.class)
                    .addAnnotatedClass(TenantBaseEntity.class)
                    .addAnnotatedClass(TenantOrderCounter.class)
                    .addAnnotatedClass(SalesOrder.class)
                    .addAnnotatedClass(SalesOrderItem.class)
                    .buildMetadata();

            PersistentClass orderBinding = metadata.getEntityBinding(SalesOrder.class.getName());
            assertThat(orderBinding.getTable().getUniqueKey("uk_sales_order_tenant_id_id"))
                    .isNotNull();
            assertThat(orderBinding.getTable().getUniqueKey("uk_sales_order_tenant_id_currency"))
                    .isNotNull();
            assertThat(orderBinding.getTable().getUniqueKey("uk_sales_order_tenant_order_number"))
                    .isNotNull();

            PersistentClass itemBinding = metadata.getEntityBinding(SalesOrderItem.class.getName());
            assertThat(itemBinding.getTable().getUniqueKey("uk_sales_order_item_line"))
                    .isNotNull();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
