package com.businessos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.catalogue.CatalogueItem;
import com.businessos.catalogue.CatalogueItemRepository;
import com.businessos.catalogue.CatalogueItemStatus;
import com.businessos.catalogue.CatalogueItemType;
import com.businessos.customer.Customer;
import com.businessos.customer.CustomerRepository;
import com.businessos.customer.CustomerStatus;
import com.businessos.customer.CustomerType;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantCapability;
import com.businessos.tenant.TenantCapabilityRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validates M11 Flyway {@code V9__orders_management.sql}, Hibernate schema validation,
 * tenant-scoped composite foreign keys, currency/quantity/precision check constraints,
 * deterministic line ordering, and repository locking inside rolled-back transactions.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class OrderSchemaValidationTests {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantCapabilityRepository capabilityRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CatalogueItemRepository catalogueItemRepository;

    @Autowired
    private TenantOrderCounterRepository counterRepository;

    @Autowired
    private SalesOrderRepository orderRepository;

    @Autowired
    private SalesOrderItemRepository orderItemRepository;

    @Autowired
    private EntityManager entityManager;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @Transactional
    void persistsOrdersSnapshotsCountersAndIsolatesQueriesAcrossTenants() {
        Tenant tenantA = tenantRepository.saveAndFlush(
                new Tenant("Orders Tenant A", BusinessType.SALON, TenantStatus.ACTIVE));
        Tenant tenantB = tenantRepository.saveAndFlush(
                new Tenant("Orders Tenant B", BusinessType.TIFFIN, TenantStatus.ACTIVE));

        // ORDERS capability defaults disabled when absent and persists cleanly when added
        assertThat(capabilityRepository.findByTenantIdAndCapability(
                tenantA.getId(), BusinessCapability.ORDERS)).isEmpty();
        capabilityRepository.saveAndFlush(
                new TenantCapability(tenantA.getId(), BusinessCapability.ORDERS, false));

        Customer customerA = customerRepository.saveAndFlush(new Customer(
                tenantA.getId(), CustomerType.PERSON, "Meera Nair", CustomerStatus.ACTIVE));
        Customer customerB = customerRepository.saveAndFlush(new Customer(
                tenantB.getId(), CustomerType.ORGANIZATION, "Acme Corp", CustomerStatus.ACTIVE));

        CatalogueItem serumA = new CatalogueItem(
                tenantA.getId(), CatalogueItemType.PRODUCT, "Hair Serum", CatalogueItemStatus.ACTIVE);
        serumA.setSku("SRM-01");
        serumA.setPricing(new BigDecimal("1.255"), "KWD");
        serumA.setUnitLabel("bottle");
        serumA = catalogueItemRepository.saveAndFlush(serumA);

        CatalogueItem facialA = new CatalogueItem(
                tenantA.getId(), CatalogueItemType.SERVICE, "Glow Facial", CatalogueItemStatus.ACTIVE);
        facialA.setDurationMinutes(45);
        facialA.setPricing(new BigDecimal("12.000"), "KWD");
        facialA.setUnitLabel("session");
        facialA = catalogueItemRepository.saveAndFlush(facialA);

        CatalogueItem mealB = new CatalogueItem(
                tenantB.getId(), CatalogueItemType.PRODUCT, "Daily Tiffin", CatalogueItemStatus.ACTIVE);
        mealB.setPricing(new BigDecimal("500"), "JPY");
        mealB = catalogueItemRepository.saveAndFlush(mealB);

        TenantOrderCounter counterA =
                counterRepository.saveAndFlush(new TenantOrderCounter(tenantA.getId(), 1L));
        long numA = counterA.allocateNextNumber();
        counterRepository.saveAndFlush(counterA);
        assertThat(numA).isEqualTo(1L);

        // Tenant A order mixing PRODUCT and SERVICE in KWD (3 decimal precision)
        SalesOrder orderA = new SalesOrder(
                tenantA.getId(),
                "ORD-000001",
                customerA.getId(),
                customerA.getDisplayName(),
                customerA.getCustomerType(),
                OrderStatus.PENDING,
                "KWD",
                new BigDecimal("14.510"));
        orderA.setNotes("Evening visit");
        orderA = orderRepository.saveAndFlush(orderA);

        // Save line 2 before line 1 to verify deterministic lineNumber ascending sort
        SalesOrderItem line2 = new SalesOrderItem(
                tenantA.getId(),
                orderA.getId(),
                2,
                facialA.getId(),
                CatalogueItemType.SERVICE,
                facialA.getName(),
                "45 min hydrating session",
                null,
                facialA.getUnitLabel(),
                facialA.getDurationMinutes(),
                facialA.getPriceAmount(),
                facialA.getCurrencyCode(),
                1);
        SalesOrderItem line1 = new SalesOrderItem(
                tenantA.getId(),
                orderA.getId(),
                1,
                serumA.getId(),
                CatalogueItemType.PRODUCT,
                serumA.getName(),
                null,
                serumA.getSku(),
                serumA.getUnitLabel(),
                null,
                serumA.getPriceAmount(),
                serumA.getCurrencyCode(),
                2);
        orderItemRepository.saveAllAndFlush(List.of(line2, line1));

        // Tenant B can also have ORD-000001 cleanly
        SalesOrder orderB = new SalesOrder(
                tenantB.getId(),
                "ORD-000001",
                customerB.getId(),
                customerB.getDisplayName(),
                customerB.getCustomerType(),
                OrderStatus.CONFIRMED,
                "JPY",
                new BigDecimal("1000"));
        orderB.setConfirmedAt(Instant.now());
        orderB = orderRepository.saveAndFlush(orderB);
        orderItemRepository.saveAndFlush(new SalesOrderItem(
                tenantB.getId(),
                orderB.getId(),
                1,
                mealB.getId(),
                CatalogueItemType.PRODUCT,
                mealB.getName(),
                null,
                null,
                null,
                null,
                new BigDecimal("500"),
                "JPY",
                2));

        entityManager.flush();
        entityManager.clear();

        // Tenant-isolated lookups and pessimistic locks
        assertThat(orderRepository.findByIdAndTenantId(orderA.getId(), tenantB.getId())).isEmpty();
        assertThat(orderRepository.findByIdAndTenantIdForUpdate(orderA.getId(), tenantA.getId()))
                .isPresent();
        assertThat(counterRepository.findByTenantIdForUpdate(tenantA.getId()))
                .isPresent()
                .get()
                .extracting(TenantOrderCounter::getNextNumber)
                .isEqualTo(2L);
        assertThat(orderRepository.findByTenantIdAndOrderNumber(tenantA.getId(), "ORD-000001"))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getTotalAmount()).isEqualByComparingTo("14.510");
                    assertThat(found.getCurrencyCode()).isEqualTo("KWD");
                });

        List<SalesOrderItem> orderedLines =
                orderItemRepository.findAllByTenantIdAndOrderIdOrderByLineNumberAsc(
                        tenantA.getId(), orderA.getId());
        assertThat(orderedLines)
                .extracting(SalesOrderItem::getLineNumber)
                .containsExactly(1, 2);
        assertThat(orderedLines.get(0).getLineTotal()).isEqualByComparingTo("2.510");
        assertThat(orderedLines.get(1).getLineTotal()).isEqualByComparingTo("12.000");
        assertThat(orderItemRepository.findAllByTenantIdAndOrderIdOrderByLineNumberAsc(
                tenantB.getId(), orderA.getId())).isEmpty();

        Page<SalesOrder> searched = orderRepository.searchByTenantId(
                tenantA.getId(),
                OrderStatus.PENDING,
                customerA.getId(),
                "meera",
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        assertThat(searched.getContent())
                .extracting(SalesOrder::getId)
                .containsExactly(orderA.getId());
    }

    @Test
    @Transactional
    void enforcesForeignKeysOrderNumberUniquenessCurrencyConsistencyAndCheckConstraints() {
        Tenant tenantA = tenantRepository.saveAndFlush(
                new Tenant("Order Constraint A", BusinessType.OTHER, TenantStatus.ACTIVE));
        Tenant tenantB = tenantRepository.saveAndFlush(
                new Tenant("Order Constraint B", BusinessType.OTHER, TenantStatus.ACTIVE));
        UUID actorId = UUID.randomUUID();

        Customer customerA = customerRepository.saveAndFlush(new Customer(
                tenantA.getId(), CustomerType.PERSON, "Customer A", CustomerStatus.ACTIVE));
        Customer customerB = customerRepository.saveAndFlush(new Customer(
                tenantB.getId(), CustomerType.PERSON, "Customer B", CustomerStatus.ACTIVE));

        CatalogueItem itemA = new CatalogueItem(
                tenantA.getId(), CatalogueItemType.PRODUCT, "Product A", CatalogueItemStatus.ACTIVE);
        itemA.setPricing(new BigDecimal("10.00"), "USD");
        itemA = catalogueItemRepository.saveAndFlush(itemA);

        CatalogueItem itemB = new CatalogueItem(
                tenantB.getId(), CatalogueItemType.PRODUCT, "Product B", CatalogueItemStatus.ACTIVE);
        itemB.setPricing(new BigDecimal("10.00"), "USD");
        itemB = catalogueItemRepository.saveAndFlush(itemB);

        SalesOrder orderA = orderRepository.saveAndFlush(new SalesOrder(
                tenantA.getId(),
                "ORD-000100",
                customerA.getId(),
                customerA.getDisplayName(),
                customerA.getCustomerType(),
                OrderStatus.PENDING,
                "USD",
                new BigDecimal("20.00")));
        entityManager.flush();

        // Duplicate order_number in same tenant rejected
        assertSqlFails(
                orderInsertSql(),
                ps -> bindOrder(
                        ps, tenantA.getId(), "ORD-000100", customerA.getId(),
                        "PENDING", "USD", BigDecimal.TEN, actorId),
                "uk_sales_order_tenant_order_number");

        // Cross-tenant customer FK rejected
        assertSqlFails(
                orderInsertSql(),
                ps -> bindOrder(
                        ps, tenantA.getId(), "ORD-000101", customerB.getId(),
                        "PENDING", "USD", BigDecimal.TEN, actorId),
                "fk_sales_order_customer");

        // Negative counter rejected
        assertSqlFails(
                "INSERT INTO tenant_order_counter (tenant_id, next_number) VALUES (?, ?)",
                ps -> {
                    ps.setObject(1, tenantA.getId());
                    ps.setLong(2, 0L);
                },
                "chk_tenant_order_counter_positive");

        // Currency mismatch between order (USD) and line item (EUR) rejected
        UUID itemAId = itemA.getId();
        UUID itemBId = itemB.getId();
        UUID orderAId = orderA.getId();

        assertSqlFails(
                orderItemInsertSql(),
                ps -> bindOrderItem(
                        ps, tenantA.getId(), orderAId, 1, itemAId, "PRODUCT", "Bad Currency",
                        null, null, new BigDecimal("10.00"), "EUR", 1, new BigDecimal("10.00"),
                        actorId),
                "fk_sales_order_item_order_currency");

        // Cross-tenant catalogue item FK rejected
        assertSqlFails(
                orderItemInsertSql(),
                ps -> bindOrderItem(
                        ps, tenantA.getId(), orderAId, 2, itemBId, "PRODUCT", "Cross Item",
                        null, null, new BigDecimal("10.00"), "USD", 1, new BigDecimal("10.00"),
                        actorId),
                "fk_sales_order_item_catalogue");

        // Mismatched line_total != unit_price * quantity rejected
        assertSqlFails(
                orderItemInsertSql(),
                ps -> bindOrderItem(
                        ps, tenantA.getId(), orderAId, 3, itemAId, "PRODUCT", "Tampered Total",
                        null, null, new BigDecimal("10.00"), "USD", 2, new BigDecimal("99.00"),
                        actorId),
                "chk_sales_order_item_line_total_exact");

        // Zero quantity rejected
        assertSqlFails(
                orderItemInsertSql(),
                ps -> bindOrderItem(
                        ps, tenantA.getId(), orderAId, 4, itemAId, "PRODUCT", "Zero Qty",
                        null, null, new BigDecimal("10.00"), "USD", 0, BigDecimal.ZERO,
                        actorId),
                "chk_sales_order_item_quantity_positive");

        // SERVICE with SKU rejected and PRODUCT with duration rejected
        assertSqlFails(
                orderItemInsertSql(),
                ps -> bindOrderItem(
                        ps, tenantA.getId(), orderAId, 5, itemAId, "SERVICE", "Svc With Sku",
                        "BAD-SKU", 30, new BigDecimal("10.00"), "USD", 1, new BigDecimal("10.00"),
                        actorId),
                "chk_sales_order_item_sku");

        assertSqlFails(
                orderItemInsertSql(),
                ps -> bindOrderItem(
                        ps, tenantA.getId(), orderAId, 6, itemAId, "PRODUCT", "Prod With Duration",
                        "SKU-1", 30, new BigDecimal("10.00"), "USD", 1, new BigDecimal("10.00"),
                        actorId),
                "chk_sales_order_item_duration");
    }

    private static String orderInsertSql() {
        return """
                INSERT INTO sales_order (
                    id, tenant_id, order_number, customer_id, customer_name_snapshot,
                    customer_type_snapshot, status, currency_code, total_amount,
                    created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
    }

    private static void bindOrder(
            PreparedStatement ps,
            UUID tenantId,
            String orderNumber,
            UUID customerId,
            String status,
            String currencyCode,
            BigDecimal totalAmount,
            UUID actorId)
            throws SQLException {
        Timestamp now = Timestamp.from(Instant.now());
        ps.setObject(1, UUID.randomUUID());
        ps.setObject(2, tenantId);
        ps.setString(3, orderNumber);
        ps.setObject(4, customerId);
        ps.setString(5, "Test Customer");
        ps.setString(6, "PERSON");
        ps.setString(7, status);
        ps.setString(8, currencyCode);
        ps.setBigDecimal(9, totalAmount);
        ps.setTimestamp(10, now);
        ps.setObject(11, actorId);
        ps.setTimestamp(12, now);
        ps.setObject(13, actorId);
    }

    private static String orderItemInsertSql() {
        return """
                INSERT INTO sales_order_item (
                    id, tenant_id, order_id, line_number, catalogue_item_id, item_type,
                    item_name, sku, duration_minutes, unit_price, currency_code,
                    quantity, line_total, created_at, created_by, updated_at, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
    }

    private static void bindOrderItem(
            PreparedStatement ps,
            UUID tenantId,
            UUID orderId,
            int lineNumber,
            UUID catalogueItemId,
            String itemType,
            String itemName,
            String sku,
            Integer durationMinutes,
            BigDecimal unitPrice,
            String currencyCode,
            int quantity,
            BigDecimal lineTotal,
            UUID actorId)
            throws SQLException {
        Timestamp now = Timestamp.from(Instant.now());
        ps.setObject(1, UUID.randomUUID());
        ps.setObject(2, tenantId);
        ps.setObject(3, orderId);
        ps.setInt(4, lineNumber);
        ps.setObject(5, catalogueItemId);
        ps.setString(6, itemType);
        ps.setString(7, itemName);
        ps.setString(8, sku);
        ps.setObject(9, durationMinutes);
        ps.setBigDecimal(10, unitPrice);
        ps.setString(11, currencyCode);
        ps.setInt(12, quantity);
        ps.setBigDecimal(13, lineTotal);
        ps.setTimestamp(14, now);
        ps.setObject(15, actorId);
        ps.setTimestamp(16, now);
        ps.setObject(17, actorId);
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private void assertSqlFails(
            String sql, StatementBinder binder, String expectedConstraintName) {
        Session session = entityManager.unwrap(Session.class);
        assertThatThrownBy(() -> session.doWork(connection -> {
            Savepoint savepoint = connection.setSavepoint();
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                binder.bind(ps);
                ps.executeUpdate();
            } catch (SQLException ex) {
                connection.rollback(savepoint);
                throw new IllegalStateException(ex.getMessage(), ex);
            }
            connection.rollback(savepoint);
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedConstraintName);
    }
}
