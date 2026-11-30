package com.businessos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.businessos.catalogue.CatalogueItem;
import com.businessos.catalogue.CatalogueItemRepository;
import com.businessos.catalogue.CatalogueItemStatus;
import com.businessos.catalogue.CatalogueItemType;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.Customer;
import com.businessos.customer.CustomerRepository;
import com.businessos.customer.CustomerStatus;
import com.businessos.customer.CustomerType;
import com.businessos.order.OrderService.CreateOrderInput;
import com.businessos.order.OrderService.OrderDetails;
import com.businessos.order.OrderService.OrderItemInput;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantCapabilityService;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

class OrderServiceUnitTests {

    private final TenantService tenantService = mock(TenantService.class);
    private final TenantCapabilityService capabilityService = mock(TenantCapabilityService.class);
    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final CatalogueItemRepository catalogueItemRepository =
            mock(CatalogueItemRepository.class);
    private final TenantOrderCounterRepository counterRepository =
            mock(TenantOrderCounterRepository.class);
    private final SalesOrderRepository orderRepository = mock(SalesOrderRepository.class);
    private final SalesOrderItemRepository orderItemRepository =
            mock(SalesOrderItemRepository.class);

    private final OrderService orderService = new OrderService(
            tenantService,
            capabilityService,
            tenantRepository,
            customerRepository,
            catalogueItemRepository,
            counterRepository,
            orderRepository,
            orderItemRepository);

    @Test
    void createsMixedProductAndServiceOrderCalculatesAuthoritativeTotalsAndInitializesCounter() {
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();

        when(tenantService.requireActiveMembership(actorId, tenantId)).thenReturn(TenantRole.STAFF);
        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(new Tenant("Glow Studio", BusinessType.SALON, TenantStatus.ACTIVE)));

        Customer customer = new Customer(
                tenantId, CustomerType.PERSON, "Asha Patel", CustomerStatus.ACTIVE);
        ReflectionTestUtils.setField(customer, "id", customerId);
        when(customerRepository.findByIdAndTenantId(customerId, tenantId))
                .thenReturn(Optional.of(customer));

        CatalogueItem serum = new CatalogueItem(
                tenantId, CatalogueItemType.PRODUCT, "Hair Serum", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(serum, "id", productId);
        serum.setDescription("Argan oil");
        serum.setSku("SRM-001");
        serum.setUnitLabel("bottle");
        serum.setPricing(new BigDecimal("1.255"), "KWD");
        serum.setAvailable(true);

        CatalogueItem haircut = new CatalogueItem(
                tenantId, CatalogueItemType.SERVICE, "Signature Cut", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(haircut, "id", serviceId);
        haircut.setDurationMinutes(45);
        haircut.setUnitLabel("session");
        haircut.setPricing(new BigDecimal("10.000"), "KWD");
        haircut.setAvailable(true);

        when(catalogueItemRepository.findByIdAndTenantId(productId, tenantId))
                .thenReturn(Optional.of(serum));
        when(catalogueItemRepository.findByIdAndTenantId(serviceId, tenantId))
                .thenReturn(Optional.of(haircut));
        when(counterRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.empty());
        when(counterRepository.saveAndFlush(any(TenantOrderCounter.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.saveAndFlush(any(SalesOrder.class))).thenAnswer(inv -> {
            SalesOrder order = inv.getArgument(0);
            ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
            return order;
        });
        when(orderItemRepository.saveAllAndFlush(anyList()))
                .thenAnswer(inv -> inv.getArgument(0));

        OrderDetails created = orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(
                        customerId,
                        "  Prefer morning slot  ",
                        List.of(
                                new OrderItemInput(productId, 2),
                                new OrderItemInput(serviceId, 1))));

        verify(capabilityService).requireCapabilityEnabled(tenantId, BusinessCapability.ORDERS);
        verify(capabilityService).requireCapabilityEnabled(tenantId, BusinessCapability.CATALOGUE);

        assertThat(created.order().getOrderNumber()).isEqualTo("ORD-000001");
        assertThat(created.order().getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(created.order().getCurrencyCode()).isEqualTo("KWD");
        assertThat(created.order().getTotalAmount()).isEqualByComparingTo("12.510");
        assertThat(created.order().getCustomerNameSnapshot()).isEqualTo("Asha Patel");
        assertThat(created.order().getNotes()).isEqualTo("Prefer morning slot");

        assertThat(created.items()).hasSize(2);
        assertThat(created.items().get(0).getLineNumber()).isEqualTo(1);
        assertThat(created.items().get(0).getItemType()).isEqualTo(CatalogueItemType.PRODUCT);
        assertThat(created.items().get(0).getSku()).isEqualTo("SRM-001");
        assertThat(created.items().get(0).getLineTotal()).isEqualByComparingTo("2.510");
        assertThat(created.items().get(1).getLineNumber()).isEqualTo(2);
        assertThat(created.items().get(1).getItemType()).isEqualTo(CatalogueItemType.SERVICE);
        assertThat(created.items().get(1).getDurationMinutes()).isEqualTo(45);
        assertThat(created.items().get(1).getLineTotal()).isEqualByComparingTo("10.000");
    }

    @Test
    void rejectsInvalidOrderInputsInactiveEntitiesQuoteItemsMixedCurrencyAndDuplicates() {
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID itemAId = UUID.randomUUID();
        UUID itemBId = UUID.randomUUID();

        when(tenantService.requireActiveMembership(actorId, tenantId)).thenReturn(TenantRole.OWNER);
        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(new Tenant("Salon", BusinessType.SALON, TenantStatus.ACTIVE)));

        // Duplicate item IDs rejected before locking
        assertThatThrownBy(() -> orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(
                        customerId,
                        null,
                        List.of(new OrderItemInput(itemAId, 1), new OrderItemInput(itemAId, 2)))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duplicate catalogue item");

        // Non-positive quantity rejected
        assertThatThrownBy(() -> orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(customerId, null, List.of(new OrderItemInput(itemAId, 0)))))
                .isInstanceOf(BadRequestException.class);

        // Inactive customer rejected (409)
        Customer inactiveCustomer = new Customer(
                tenantId, CustomerType.PERSON, "Former Client", CustomerStatus.INACTIVE);
        ReflectionTestUtils.setField(inactiveCustomer, "id", customerId);
        when(customerRepository.findByIdAndTenantId(customerId, tenantId))
                .thenReturn(Optional.of(inactiveCustomer));

        assertThatThrownBy(() -> orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(customerId, null, List.of(new OrderItemInput(itemAId, 1)))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("inactive customer");

        // Switch to active customer
        Customer activeCustomer = new Customer(
                tenantId, CustomerType.PERSON, "Active Client", CustomerStatus.ACTIVE);
        ReflectionTestUtils.setField(activeCustomer, "id", customerId);
        when(customerRepository.findByIdAndTenantId(customerId, tenantId))
                .thenReturn(Optional.of(activeCustomer));

        // Unavailable item rejected (409)
        CatalogueItem unavailable = new CatalogueItem(
                tenantId, CatalogueItemType.PRODUCT, "Out Item", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(unavailable, "id", itemAId);
        unavailable.setPricing(new BigDecimal("100"), "JPY");
        unavailable.setAvailable(false);
        when(catalogueItemRepository.findByIdAndTenantId(itemAId, tenantId))
                .thenReturn(Optional.of(unavailable));

        assertThatThrownBy(() -> orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(customerId, null, List.of(new OrderItemInput(itemAId, 1)))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("inactive or unavailable");

        // Quote-based item (null price) rejected (400)
        CatalogueItem quoteItem = new CatalogueItem(
                tenantId, CatalogueItemType.SERVICE, "Custom Bridal", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(quoteItem, "id", itemAId);
        quoteItem.setAvailable(true);
        when(catalogueItemRepository.findByIdAndTenantId(itemAId, tenantId))
                .thenReturn(Optional.of(quoteItem));

        assertThatThrownBy(() -> orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(customerId, null, List.of(new OrderItemInput(itemAId, 1)))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("fixed price");

        // Mixed currency items rejected (400)
        CatalogueItem inrItem = new CatalogueItem(
                tenantId, CatalogueItemType.PRODUCT, "Tiffin", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(inrItem, "id", itemAId);
        inrItem.setPricing(new BigDecimal("180.00"), "INR");
        CatalogueItem usdItem = new CatalogueItem(
                tenantId, CatalogueItemType.SERVICE, "Delivery", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(usdItem, "id", itemBId);
        usdItem.setPricing(new BigDecimal("5.00"), "USD");
        when(catalogueItemRepository.findByIdAndTenantId(itemAId, tenantId))
                .thenReturn(Optional.of(inrItem));
        when(catalogueItemRepository.findByIdAndTenantId(itemBId, tenantId))
                .thenReturn(Optional.of(usdItem));

        assertThatThrownBy(() -> orderService.createOrder(
                actorId,
                tenantId,
                new CreateOrderInput(
                        customerId,
                        null,
                        List.of(new OrderItemInput(itemAId, 1), new OrderItemInput(itemBId, 1)))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("same currency");

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void enforcesCapabilityGatingStatusAuthorizationAndTransitionGuards() {
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        // Disabled ORDERS blocks reads & writes cleanly
        when(tenantService.requireActiveMembership(actorId, tenantId)).thenReturn(TenantRole.OWNER);
        doThrow(new ConflictException("The Orders & Sales capability is not enabled for this workspace"))
                .when(capabilityService)
                .requireCapabilityEnabled(tenantId, BusinessCapability.ORDERS);

        assertThatThrownBy(() -> orderService.getOrder(actorId, tenantId, orderId))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> orderService.updateOrderStatus(
                actorId, tenantId, orderId, OrderStatus.CONFIRMED, null))
                .isInstanceOf(ConflictException.class);

        // STAFF cannot cancel orders (403)
        doThrow(new AccessDeniedException("Insufficient tenant role permissions"))
                .when(tenantService)
                .requireActiveMembershipWithRoles(
                        actorId,
                        tenantId,
                        EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER));

        assertThatThrownBy(() -> orderService.updateOrderStatus(
                actorId, tenantId, orderId, OrderStatus.CANCELLED, "Customer requested"))
                .isInstanceOf(AccessDeniedException.class);

        // Cancellation reason rejected for non-CANCELLED statuses
        TenantCapabilityService cleanCapService = mock(TenantCapabilityService.class);
        OrderService activeOrderService = new OrderService(
                tenantService,
                cleanCapService,
                tenantRepository,
                customerRepository,
                catalogueItemRepository,
                counterRepository,
                orderRepository,
                orderItemRepository);

        assertThatThrownBy(() -> activeOrderService.updateOrderStatus(
                actorId, tenantId, orderId, OrderStatus.CONFIRMED, "Should not be allowed"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("only supported when cancelling");

        // Invalid transition returns 409 Conflict
        SalesOrder completedOrder = new SalesOrder(
                tenantId,
                "ORD-000009",
                UUID.randomUUID(),
                "Rohan",
                CustomerType.PERSON,
                OrderStatus.COMPLETED,
                "INR",
                new BigDecimal("180.00"));
        ReflectionTestUtils.setField(completedOrder, "id", orderId);
        when(orderRepository.findByIdAndTenantIdForUpdate(eq(orderId), eq(tenantId)))
                .thenReturn(Optional.of(completedOrder));

        assertThatThrownBy(() -> activeOrderService.updateOrderStatus(
                actorId, tenantId, orderId, OrderStatus.IN_PROGRESS, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("COMPLETED to IN_PROGRESS");

        // Missing order returns 404
        UUID unknownOrderId = UUID.randomUUID();
        when(orderRepository.findByIdAndTenantIdForUpdate(unknownOrderId, tenantId))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> activeOrderService.updateOrderStatus(
                actorId, tenantId, unknownOrderId, OrderStatus.CONFIRMED, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
