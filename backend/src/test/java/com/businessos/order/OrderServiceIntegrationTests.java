package com.businessos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.businessos.catalogue.CatalogueItem;
import com.businessos.catalogue.CatalogueItemStatus;
import com.businessos.catalogue.CatalogueItemType;
import com.businessos.catalogue.CatalogueService;
import com.businessos.catalogue.CatalogueService.CatalogueItemInput;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.Customer;
import com.businessos.customer.CustomerService;
import com.businessos.customer.CustomerType;
import com.businessos.order.OrderService.CreateOrderInput;
import com.businessos.order.OrderService.OrderDetails;
import com.businessos.order.OrderService.OrderItemInput;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.TenantCapabilityService;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * End-to-end PostgreSQL 16 service integration tests for M11 {@link OrderService}:
 * mixed Product/Service orders, multi-currency precision (INR/JPY/KWD), snapshot preservation,
 * capability gating, RBAC, lifecycle transitions, concurrent numbering, concurrency locking,
 * and transaction rollback integrity.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class OrderServiceIntegrationTests {

    @Autowired
    private OrderService orderService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private TenantCapabilityService capabilityService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private CatalogueService catalogueService;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMembershipRepository tenantMembershipRepository;

    @MockitoSpyBean
    private SalesOrderItemRepository salesOrderItemRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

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
    void supportsSnapshotsPrecisionGatingPermissionsFilteringAndLifecycleEndToEnd() {
        AppUser owner = saveActiveUser("m11-owner");
        AppUser admin = saveActiveUser("m11-admin");
        AppUser manager = saveActiveUser("m11-manager");
        AppUser staff = saveActiveUser("m11-staff");
        AppUser outsider = saveActiveUser("m11-outsider");

        UUID tenantA = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Lotus Ops", BusinessType.OTHER)).tenantId();
        UUID tenantB = tenantService.createTenant(
                outsider.getId(), new CreateTenantRequest("External Salon", BusinessType.SALON))
                .tenantId();

        addMember(tenantA, admin, TenantRole.ADMIN);
        addMember(tenantA, manager, TenantRole.MANAGER);
        addMember(tenantA, staff, TenantRole.STAFF);

        // ORDERS defaults disabled; only OWNER/ADMIN can enable
        assertThatThrownBy(() -> capabilityService.setCapabilityEnabled(
                manager.getId(), tenantA, BusinessCapability.ORDERS, true))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> capabilityService.setCapabilityEnabled(
                staff.getId(), tenantA, BusinessCapability.ORDERS, true))
                .isInstanceOf(AccessDeniedException.class);

        capabilityService.setCapabilityEnabled(
                admin.getId(), tenantA, BusinessCapability.ORDERS, true);

        // ORDERS enabled but CATALOGUE still disabled -> create blocked (409)
        Customer activeCustomerA = customerService.createCustomer(
                staff.getId(), tenantA, CustomerType.PERSON, "Meera Nair", null, null, null, null);
        assertThatThrownBy(() -> orderService.createOrder(
                staff.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(new OrderItemInput(UUID.randomUUID(), 1)))))
                .isInstanceOf(ConflictException.class);

        // Enable CATALOGUE on tenantA and tenantB
        capabilityService.setCapabilityEnabled(
                owner.getId(), tenantA, BusinessCapability.CATALOGUE, true);
        capabilityService.setCapabilityEnabled(
                outsider.getId(), tenantB, BusinessCapability.CATALOGUE, true);
        capabilityService.setCapabilityEnabled(
                outsider.getId(), tenantB, BusinessCapability.ORDERS, true);

        // Create INR, JPY (0-decimal), and KWD (3-decimal) offerings + inactive/quote items
        CatalogueItem inrTiffin = catalogueService.createItem(
                manager.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Veg Executive Tiffin",
                        "Home-style meal",
                        null,
                        "TIF-INR-1",
                        new BigDecimal("180.50"),
                        "INR",
                        "box",
                        null,
                        true));
        CatalogueItem inrDeliverySetup = catalogueService.createItem(
                manager.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Table Setup",
                        "On-site setup",
                        null,
                        null,
                        new BigDecimal("250.00"),
                        "INR",
                        "visit",
                        30,
                        true));
        CatalogueItem jpyTea = catalogueService.createItem(
                manager.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Matcha Tin",
                        null,
                        null,
                        "JPY-TEA",
                        new BigDecimal("500"),
                        "JPY",
                        "tin",
                        null,
                        true));
        CatalogueItem kwdSerum = catalogueService.createItem(
                manager.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Oud Serum",
                        null,
                        null,
                        "KWD-SRM",
                        new BigDecimal("1.255"),
                        "KWD",
                        "bottle",
                        null,
                        true));
        CatalogueItem quoteService = catalogueService.createItem(
                manager.getId(),
                tenantA,
                new CatalogueItemInput(
                        CatalogueItemType.SERVICE,
                        "Custom Catering",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        120,
                        true));

        Customer outsiderCustomer = customerService.createCustomer(
                outsider.getId(), tenantB, CustomerType.PERSON, "Tenant B Buyer", null, null, null, null);
        CatalogueItem outsiderItem = catalogueService.createItem(
                outsider.getId(),
                tenantB,
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Foreign Shampoo",
                        null,
                        null,
                        "EXT-1",
                        new BigDecimal("25.00"),
                        "USD",
                        null,
                        null,
                        true));

        // Mixed PRODUCT + SERVICE INR order created by STAFF
        OrderDetails inrOrder = orderService.createOrder(
                staff.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        "Leave at reception",
                        List.of(
                                new OrderItemInput(inrTiffin.getId(), 2),
                                new OrderItemInput(inrDeliverySetup.getId(), 1))));
        assertThat(inrOrder.order().getOrderNumber()).isEqualTo("ORD-000001");
        assertThat(inrOrder.order().getTotalAmount()).isEqualByComparingTo("611.00");
        assertThat(inrOrder.order().getStatus()).isEqualTo(OrderStatus.PENDING);

        // JPY (0 decimal) and KWD (3 decimal) orders increment per-tenant order number
        OrderDetails jpyOrder = orderService.createOrder(
                staff.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(new OrderItemInput(jpyTea.getId(), 3))));
        assertThat(jpyOrder.order().getOrderNumber()).isEqualTo("ORD-000002");
        assertThat(jpyOrder.order().getTotalAmount()).isEqualByComparingTo("1500");

        OrderDetails kwdOrder = orderService.createOrder(
                manager.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(new OrderItemInput(kwdSerum.getId(), 3))));
        assertThat(kwdOrder.order().getOrderNumber()).isEqualTo("ORD-000003");
        assertThat(kwdOrder.order().getTotalAmount()).isEqualByComparingTo("3.765");

        // Cross-tenant customer / catalogue item rejected (404)
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        outsiderCustomer.getId(),
                        null,
                        List.of(new OrderItemInput(inrTiffin.getId(), 1)))))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(new OrderItemInput(outsiderItem.getId(), 1)))))
                .isInstanceOf(ResourceNotFoundException.class);

        // Quote-based & mixed-currency rejected (400)
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(new OrderItemInput(quoteService.getId(), 1)))))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(
                                new OrderItemInput(inrTiffin.getId(), 1),
                                new OrderItemInput(jpyTea.getId(), 1)))))
                .isInstanceOf(BadRequestException.class);

        // Rename/reprice/deactivate catalogue items & customer + disable CATALOGUE
        catalogueService.updateItem(
                owner.getId(),
                tenantA,
                inrTiffin.getId(),
                new CatalogueItemInput(
                        CatalogueItemType.PRODUCT,
                        "Renamed Luxury Tiffin",
                        "Updated desc",
                        null,
                        "TIF-INR-NEW",
                        new BigDecimal("999.00"),
                        "INR",
                        "plate",
                        null,
                        false));
        catalogueService.updateItemStatus(
                owner.getId(), tenantA, inrDeliverySetup.getId(), CatalogueItemStatus.INACTIVE);
        customerService.updateCustomer(
                owner.getId(),
                tenantA,
                activeCustomerA.getId(),
                CustomerType.PERSON,
                "Meera Changed",
                null,
                null,
                null,
                null);
        customerService.deactivateCustomer(owner.getId(), tenantA, activeCustomerA.getId());
        capabilityService.setCapabilityEnabled(
                owner.getId(), tenantA, BusinessCapability.CATALOGUE, false);

        entityManager.flush();
        entityManager.clear();

        // Historical order snapshots remain completely untouched & accessible while CATALOGUE disabled
        OrderDetails fetchedHistorical =
                orderService.getOrder(staff.getId(), tenantA, inrOrder.order().getId());
        assertThat(fetchedHistorical.order().getCustomerNameSnapshot()).isEqualTo("Meera Nair");
        assertThat(fetchedHistorical.order().getTotalAmount()).isEqualByComparingTo("611.00");
        assertThat(fetchedHistorical.items().get(0).getItemName()).isEqualTo("Veg Executive Tiffin");
        assertThat(fetchedHistorical.items().get(0).getUnitPrice()).isEqualByComparingTo("180.50");
        assertThat(fetchedHistorical.items().get(0).getSku()).isEqualTo("TIF-INR-1");
        assertThat(fetchedHistorical.items().get(1).getItemName()).isEqualTo("Table Setup");
        assertThat(fetchedHistorical.items().get(1).getDurationMinutes()).isEqualTo(30);

        // Search & filters work when CATALOGUE is disabled
        Page<SalesOrder> filtered = orderService.listOrders(
                staff.getId(),
                tenantA,
                OrderStatus.PENDING,
                activeCustomerA.getId(),
                "ORD-000001",
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "orderNumber")));
        assertThat(filtered.getContent()).extracting(SalesOrder::getId)
                .containsExactly(inrOrder.order().getId());

        // Existing order lifecycle transitions still work despite inactive items & disabled CATALOGUE
        OrderDetails confirmed = orderService.updateOrderStatus(
                staff.getId(), tenantA, inrOrder.order().getId(), OrderStatus.CONFIRMED, null);
        assertThat(confirmed.order().getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(confirmed.order().getConfirmedAt()).isNotNull();

        OrderDetails inProgress = orderService.updateOrderStatus(
                staff.getId(), tenantA, inrOrder.order().getId(), OrderStatus.IN_PROGRESS, null);
        assertThat(inProgress.order().getStatus()).isEqualTo(OrderStatus.IN_PROGRESS);

        // STAFF cannot cancel (403); MANAGER can cancel
        assertThatThrownBy(() -> orderService.updateOrderStatus(
                staff.getId(), tenantA, inrOrder.order().getId(), OrderStatus.CANCELLED, "No show"))
                .isInstanceOf(AccessDeniedException.class);

        OrderDetails cancelled = orderService.updateOrderStatus(
                manager.getId(),
                tenantA,
                inrOrder.order().getId(),
                OrderStatus.CANCELLED,
                "Customer cancelled");
        assertThat(cancelled.order().getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(cancelled.order().getCancelledAt()).isNotNull();
        assertThat(cancelled.order().getCancellationReason()).isEqualTo("Customer cancelled");

        // Terminal states reject further transitions (409)
        assertThatThrownBy(() -> orderService.updateOrderStatus(
                owner.getId(), tenantA, inrOrder.order().getId(), OrderStatus.COMPLETED, null))
                .isInstanceOf(ConflictException.class);

        // Direct PENDING -> COMPLETED path works and is terminal
        OrderDetails completed = orderService.updateOrderStatus(
                staff.getId(), tenantA, jpyOrder.order().getId(), OrderStatus.COMPLETED, null);
        assertThat(completed.order().getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(completed.order().getCompletedAt()).isNotNull();
        assertThatThrownBy(() -> orderService.updateOrderStatus(
                owner.getId(), tenantA, jpyOrder.order().getId(), OrderStatus.CANCELLED, "Late"))
                .isInstanceOf(ConflictException.class);

        // Inactive customer rejects new order once CATALOGUE re-enabled
        capabilityService.setCapabilityEnabled(
                owner.getId(), tenantA, BusinessCapability.CATALOGUE, true);
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        activeCustomerA.getId(),
                        null,
                        List.of(new OrderItemInput(jpyTea.getId(), 1)))))
                .isInstanceOf(ConflictException.class);

        // Unavailable/inactive item rejects new order for active customer
        Customer secondCustomer = customerService.createCustomer(
                owner.getId(), tenantA, CustomerType.PERSON, "Second Buyer", null, null, null, null);
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        secondCustomer.getId(),
                        null,
                        List.of(new OrderItemInput(inrTiffin.getId(), 1)))))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> orderService.createOrder(
                owner.getId(),
                tenantA,
                new CreateOrderInput(
                        secondCustomer.getId(),
                        null,
                        List.of(new OrderItemInput(inrDeliverySetup.getId(), 1)))))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void concurrentFirstTimeOrderCreationGeneratesUniqueSequentialOrderNumbersPerTenant()
            throws Exception {
        UUID tenantA = null;
        UUID tenantB = null;
        List<UUID> userIds = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(6);
        try {
            AppUser ownerA = saveCommittedUser("m11-conc-a");
            AppUser ownerB = saveCommittedUser("m11-conc-b");
            userIds.addAll(List.of(ownerA.getId(), ownerB.getId()));

            tenantA = tenantService.createTenant(
                    ownerA.getId(), new CreateTenantRequest("Concurrent Orders A", BusinessType.SALON))
                    .tenantId();
            tenantB = tenantService.createTenant(
                    ownerB.getId(), new CreateTenantRequest("Concurrent Orders B", BusinessType.TIFFIN))
                    .tenantId();
            UUID finalTenantA = tenantA;
            UUID finalTenantB = tenantB;

            capabilityService.setCapabilityEnabled(
                    ownerA.getId(), finalTenantA, BusinessCapability.CATALOGUE, true);
            capabilityService.setCapabilityEnabled(
                    ownerA.getId(), finalTenantA, BusinessCapability.ORDERS, true);
            capabilityService.setCapabilityEnabled(
                    ownerB.getId(), finalTenantB, BusinessCapability.CATALOGUE, true);
            capabilityService.setCapabilityEnabled(
                    ownerB.getId(), finalTenantB, BusinessCapability.ORDERS, true);

            Customer customerA = customerService.createCustomer(
                    ownerA.getId(), finalTenantA, CustomerType.PERSON, "Conc A", null, null, null, null);
            Customer customerB = customerService.createCustomer(
                    ownerB.getId(), finalTenantB, CustomerType.PERSON, "Conc B", null, null, null, null);

            CatalogueItem itemA = catalogueService.createItem(
                    ownerA.getId(),
                    finalTenantA,
                    new CatalogueItemInput(
                            CatalogueItemType.PRODUCT,
                            "Item A",
                            null,
                            null,
                            null,
                            new BigDecimal("10.00"),
                            "USD",
                            null,
                            null,
                            true));
            CatalogueItem itemB = catalogueService.createItem(
                    ownerB.getId(),
                    finalTenantB,
                    new CatalogueItemInput(
                            CatalogueItemType.PRODUCT,
                            "Item B",
                            null,
                            null,
                            null,
                            new BigDecimal("15.00"),
                            "USD",
                            null,
                            null,
                            true));

            int concurrentCountA = 5;
            CountDownLatch ready = new CountDownLatch(concurrentCountA + 1);
            CountDownLatch start = new CountDownLatch(1);
            List<Callable<String>> tasks = new ArrayList<>();

            for (int i = 0; i < concurrentCountA; i++) {
                tasks.add(() -> {
                    ready.countDown();
                    start.await();
                    return orderService.createOrder(
                            ownerA.getId(),
                            finalTenantA,
                            new CreateOrderInput(
                                    customerA.getId(),
                                    null,
                                    List.of(new OrderItemInput(itemA.getId(), 1))))
                            .order()
                            .getOrderNumber();
                });
            }
            // Concurrent tenantB creation verifies counter independence
            Future<String> tenantBFuture = executor.submit(() -> {
                ready.countDown();
                start.await();
                return orderService.createOrder(
                        ownerB.getId(),
                        finalTenantB,
                        new CreateOrderInput(
                                customerB.getId(),
                                null,
                                List.of(new OrderItemInput(itemB.getId(), 1))))
                        .order()
                        .getOrderNumber();
            });

            List<Future<String>> tenantAFutures = new ArrayList<>();
            for (Callable<String> task : tasks) {
                tenantAFutures.add(executor.submit(task));
            }

            ready.await();
            start.countDown();

            Set<String> tenantANumbers = new HashSet<>();
            for (Future<String> future : tenantAFutures) {
                tenantANumbers.add(future.get());
            }
            assertThat(tenantANumbers).containsExactlyInAnyOrder(
                    "ORD-000001", "ORD-000002", "ORD-000003", "ORD-000004", "ORD-000005");
            assertThat(tenantBFuture.get()).isEqualTo("ORD-000001");
        } finally {
            executor.shutdownNow();
            cleanupTenantAndUsers(tenantA, List.of());
            cleanupTenantAndUsers(tenantB, userIds);
        }
    }

    @Test
    void rollsBackCounterAndOrderOnFailureAndSerializesConcurrentStatusUpdates() throws Exception {
        UUID tenantId = null;
        List<UUID> userIds = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            AppUser owner = saveCommittedUser("m11-rb-owner");
            userIds.add(owner.getId());
            tenantId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Rollback Orders", BusinessType.OTHER))
                    .tenantId();
            UUID finalTenantId = tenantId;

            capabilityService.setCapabilityEnabled(
                    owner.getId(), finalTenantId, BusinessCapability.CATALOGUE, true);
            capabilityService.setCapabilityEnabled(
                    owner.getId(), finalTenantId, BusinessCapability.ORDERS, true);

            Customer customer = customerService.createCustomer(
                    owner.getId(), finalTenantId, CustomerType.PERSON, "Rollback Buyer", null, null, null, null);
            CatalogueItem item = catalogueService.createItem(
                    owner.getId(),
                    finalTenantId,
                    new CatalogueItemInput(
                            CatalogueItemType.SERVICE,
                            "Consult",
                            null,
                            null,
                            null,
                            new BigDecimal("100.00"),
                            "USD",
                            null,
                            30,
                            true));

            // 1. Fail item persistence -> counter & order must roll back together
            doThrow(new IllegalStateException("Simulated order item write failure"))
                    .when(salesOrderItemRepository)
                    .saveAllAndFlush(anyList());

            try {
                assertThatThrownBy(() -> orderService.createOrder(
                        owner.getId(),
                        finalTenantId,
                        new CreateOrderInput(
                                customer.getId(),
                                null,
                                List.of(new OrderItemInput(item.getId(), 2)))))
                        .isInstanceOf(IllegalStateException.class);
            } finally {
                reset(salesOrderItemRepository);
            }

            // Subsequent valid order must still receive ORD-000001 with 0 orphaned orders
            OrderDetails order = orderService.createOrder(
                    owner.getId(),
                    finalTenantId,
                    new CreateOrderInput(
                            customer.getId(),
                            null,
                            List.of(new OrderItemInput(item.getId(), 2))));
            assertThat(order.order().getOrderNumber()).isEqualTo("ORD-000001");
            assertThat(orderService.listOrders(
                    owner.getId(), finalTenantId, null, null, null, PageRequest.of(0, 10))
                    .getTotalElements()).isEqualTo(1L);

            // 2. Concurrent terminal transitions: COMPLETED vs CANCELLED -> one wins, one throws ConflictException
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<Throwable> completeResult = executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    orderService.updateOrderStatus(
                            owner.getId(),
                            finalTenantId,
                            order.order().getId(),
                            OrderStatus.COMPLETED,
                            null);
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            });
            Future<Throwable> cancelResult = executor.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    orderService.updateOrderStatus(
                            owner.getId(),
                            finalTenantId,
                            order.order().getId(),
                            OrderStatus.CANCELLED,
                            "Race test");
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            });

            ready.await();
            start.countDown();

            Throwable first = completeResult.get();
            Throwable second = cancelResult.get();
            List<Throwable> failures = new ArrayList<>();
            if (first != null) {
                failures.add(first);
            }
            if (second != null) {
                failures.add(second);
            }
            assertThat(failures).singleElement().isInstanceOf(ConflictException.class);
        } finally {
            executor.shutdownNow();
            cleanupTenantAndUsers(tenantId, userIds);
        }
    }

    private void addMember(UUID tenantId, AppUser user, TenantRole role) {
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantRepository.findById(tenantId).orElseThrow(),
                user,
                role,
                TenantMembershipStatus.ACTIVE));
    }

    private AppUser saveActiveUser(String prefix) {
        String suffix = UUID.randomUUID().toString();
        return appUserRepository.saveAndFlush(new AppUser(
                prefix + "-" + suffix,
                prefix + "+" + suffix.substring(0, 8) + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE));
    }

    private AppUser saveCommittedUser(String prefix) {
        return transactionTemplate.execute(status -> saveActiveUser(prefix));
    }

    private void cleanupTenantAndUsers(UUID tenantId, List<UUID> userIds) {
        transactionTemplate.executeWithoutResult(status -> {
            if (tenantId != null) {
                entityManager.createNativeQuery(
                        "DELETE FROM sales_order_item WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM sales_order WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM tenant_order_counter WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM catalogue_item WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM catalogue_category WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM customer WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM tenant_capability WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM tenant_configuration WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM tenant_membership WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                        "DELETE FROM tenant WHERE id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
            }
            if (userIds != null && !userIds.isEmpty()) {
                entityManager.createNativeQuery(
                        "DELETE FROM app_user WHERE id IN :userIds")
                        .setParameter("userIds", userIds)
                        .executeUpdate();
            }
        });
    }
}
