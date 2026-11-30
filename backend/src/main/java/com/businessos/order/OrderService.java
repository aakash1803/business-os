package com.businessos.order;

import com.businessos.catalogue.CatalogueItem;
import com.businessos.catalogue.CatalogueItemRepository;
import com.businessos.catalogue.CatalogueItemStatus;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.Customer;
import com.businessos.customer.CustomerRepository;
import com.businessos.customer.CustomerStatus;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.TenantCapabilityService;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service layer for generic tenant-scoped order creation, snapshot preservation, retrieval,
 * and lifecycle status management.
 */
@Service
@Profile("!test")
public class OrderService {

    static final int MAX_NOTES_LENGTH = 2000;
    static final int MAX_CANCELLATION_REASON_LENGTH = 500;
    static final int MAX_ORDER_ITEMS = 100;
    static final int MAX_ITEM_QUANTITY = 100_000;
    private static final BigDecimal MAX_TOTAL_AMOUNT = new BigDecimal("99999999999999999.999");

    private static final Set<TenantRole> CANCEL_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER);

    private final TenantService tenantService;
    private final TenantCapabilityService tenantCapabilityService;
    private final TenantRepository tenantRepository;
    private final CustomerRepository customerRepository;
    private final CatalogueItemRepository catalogueItemRepository;
    private final TenantOrderCounterRepository orderCounterRepository;
    private final SalesOrderRepository orderRepository;
    private final SalesOrderItemRepository orderItemRepository;

    public OrderService(
            TenantService tenantService,
            TenantCapabilityService tenantCapabilityService,
            TenantRepository tenantRepository,
            CustomerRepository customerRepository,
            CatalogueItemRepository catalogueItemRepository,
            TenantOrderCounterRepository orderCounterRepository,
            SalesOrderRepository orderRepository,
            SalesOrderItemRepository orderItemRepository) {
        this.tenantService = tenantService;
        this.tenantCapabilityService = tenantCapabilityService;
        this.tenantRepository = tenantRepository;
        this.customerRepository = customerRepository;
        this.catalogueItemRepository = catalogueItemRepository;
        this.orderCounterRepository = orderCounterRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
    }

    @Transactional
    public OrderDetails createOrder(UUID userId, UUID tenantId, CreateOrderInput input) {
        tenantService.requireActiveMembership(userId, tenantId);
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.ORDERS);
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.CATALOGUE);

        ValidatedOrderInput validated = validateCreateInput(input);

        // Lock active tenant first so concurrent first-time counter creation cannot race.
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        Customer customer = customerRepository.findByIdAndTenantId(validated.customerId(), tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            throw new ConflictException("Cannot create an order for an inactive customer");
        }

        ResolvedOrderLines resolvedLines = resolveAndPriceOrderLines(tenantId, validated.items());

        TenantOrderCounter counter = orderCounterRepository.findByTenantIdForUpdate(tenantId)
                .orElseGet(() -> new TenantOrderCounter(tenantId));
        long sequenceNumber = counter.allocateNextNumber();
        orderCounterRepository.saveAndFlush(counter);
        String orderNumber = formatOrderNumber(sequenceNumber);

        SalesOrder order = new SalesOrder(
                tenantId,
                orderNumber,
                customer.getId(),
                customer.getDisplayName(),
                customer.getCustomerType(),
                OrderStatus.PENDING,
                resolvedLines.currencyCode(),
                resolvedLines.totalAmount());
        order.setNotes(validated.notes());
        SalesOrder savedOrder = orderRepository.saveAndFlush(order);

        List<SalesOrderItem> lineEntities = new ArrayList<>(resolvedLines.lines().size());
        int lineNumber = 1;
        for (ResolvedOrderLine line : resolvedLines.lines()) {
            CatalogueItem item = line.catalogueItem();
            lineEntities.add(new SalesOrderItem(
                    tenantId,
                    savedOrder.getId(),
                    lineNumber++,
                    item.getId(),
                    item.getItemType(),
                    item.getName(),
                    item.getDescription(),
                    item.getSku(),
                    item.getUnitLabel(),
                    item.getDurationMinutes(),
                    line.unitPrice(),
                    resolvedLines.currencyCode(),
                    line.quantity()));
        }
        List<SalesOrderItem> savedItems = orderItemRepository.saveAllAndFlush(lineEntities);

        return new OrderDetails(savedOrder, savedItems);
    }

    @Transactional(readOnly = true)
    public OrderDetails getOrder(UUID userId, UUID tenantId, UUID orderId) {
        tenantService.requireActiveMembership(userId, tenantId);
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.ORDERS);

        SalesOrder order = orderRepository.findByIdAndTenantId(orderId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        List<SalesOrderItem> items =
                orderItemRepository.findAllByTenantIdAndOrderIdOrderByLineNumberAsc(
                        tenantId, orderId);
        return new OrderDetails(order, items);
    }

    @Transactional(readOnly = true)
    public Page<SalesOrder> listOrders(
            UUID userId,
            UUID tenantId,
            OrderStatus status,
            UUID customerId,
            String search,
            Pageable pageable) {
        tenantService.requireActiveMembership(userId, tenantId);
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.ORDERS);

        return orderRepository.searchByTenantId(
                tenantId, status, customerId, search, resolvePageable(pageable));
    }

    @Transactional
    public OrderDetails updateOrderStatus(
            UUID userId,
            UUID tenantId,
            UUID orderId,
            OrderStatus targetStatus,
            String cancellationReason) {
        if (targetStatus == null) {
            throw new BadRequestException("Target order status is required");
        }
        if (targetStatus == OrderStatus.CANCELLED) {
            tenantService.requireActiveMembershipWithRoles(userId, tenantId, CANCEL_ROLES);
        } else {
            tenantService.requireActiveMembership(userId, tenantId);
        }
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.ORDERS);

        String normalizedReason = normalizeOptional(
                cancellationReason, "Cancellation reason", MAX_CANCELLATION_REASON_LENGTH);
        if (targetStatus != OrderStatus.CANCELLED && normalizedReason != null) {
            throw new BadRequestException(
                    "Cancellation reason is only supported when cancelling an order");
        }

        SalesOrder order = orderRepository.findByIdAndTenantIdForUpdate(orderId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (!order.getStatus().canTransitionTo(targetStatus)) {
            throw new ConflictException(
                    "Cannot transition order from " + order.getStatus() + " to " + targetStatus);
        }

        Instant now = Instant.now();
        order.setStatus(targetStatus);
        if (targetStatus == OrderStatus.CONFIRMED && order.getConfirmedAt() == null) {
            order.setConfirmedAt(now);
        } else if (targetStatus == OrderStatus.COMPLETED) {
            order.setCompletedAt(now);
        } else if (targetStatus == OrderStatus.CANCELLED) {
            order.setCancelledAt(now);
            order.setCancellationReason(normalizedReason);
        }

        SalesOrder savedOrder = orderRepository.saveAndFlush(order);
        List<SalesOrderItem> items =
                orderItemRepository.findAllByTenantIdAndOrderIdOrderByLineNumberAsc(
                        tenantId, orderId);
        return new OrderDetails(savedOrder, items);
    }

    private ResolvedOrderLines resolveAndPriceOrderLines(
            UUID tenantId, List<OrderItemInput> requestedItems) {
        List<ResolvedOrderLine> resolved = new ArrayList<>(requestedItems.size());
        String orderCurrency = null;
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (OrderItemInput lineInput : requestedItems) {
            CatalogueItem item = catalogueItemRepository
                    .findByIdAndTenantId(lineInput.catalogueItemId(), tenantId)
                    .orElseThrow(() -> new ResourceNotFoundException("Catalogue item not found"));

            if (item.getStatus() != CatalogueItemStatus.ACTIVE || !item.isAvailable()) {
                throw new ConflictException(
                        "Catalogue item '" + item.getName() + "' is inactive or unavailable");
            }

            BigDecimal unitPrice = item.getPriceAmount();
            String itemCurrency = item.getCurrencyCode();
            if (unitPrice == null || itemCurrency == null) {
                throw new BadRequestException(
                        "Catalogue item '"
                                + item.getName()
                                + "' does not have a fixed price and cannot be ordered");
            }

            if (orderCurrency == null) {
                orderCurrency = itemCurrency;
            } else if (!orderCurrency.equals(itemCurrency)) {
                throw new BadRequestException(
                        "All items in an order must use the same currency ("
                                + orderCurrency
                                + ")");
            }

            int quantity = lineInput.quantity();
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
            totalAmount = totalAmount.add(lineTotal);
            if (totalAmount.compareTo(MAX_TOTAL_AMOUNT) > 0) {
                throw new BadRequestException("Order total exceeds the maximum supported amount");
            }

            resolved.add(new ResolvedOrderLine(item, unitPrice, quantity));
        }

        return new ResolvedOrderLines(orderCurrency, totalAmount, resolved);
    }

    private static ValidatedOrderInput validateCreateInput(CreateOrderInput input) {
        if (input == null) {
            throw new BadRequestException("Order details are required");
        }
        if (input.customerId() == null) {
            throw new BadRequestException("Customer ID is required");
        }
        if (input.items() == null || input.items().isEmpty()) {
            throw new BadRequestException("At least one catalogue item is required");
        }
        if (input.items().size() > MAX_ORDER_ITEMS) {
            throw new BadRequestException(
                    "An order cannot contain more than " + MAX_ORDER_ITEMS + " items");
        }

        String normalizedNotes = normalizeOptional(input.notes(), "Notes", MAX_NOTES_LENGTH);
        Set<UUID> seenCatalogueIds = new HashSet<>();
        List<OrderItemInput> validatedItems = new ArrayList<>(input.items().size());

        for (OrderItemInput item : input.items()) {
            if (item == null || item.catalogueItemId() == null) {
                throw new BadRequestException("Catalogue item ID is required for each order item");
            }
            if (!seenCatalogueIds.add(item.catalogueItemId())) {
                throw new BadRequestException(
                        "Duplicate catalogue item ID in order: " + item.catalogueItemId());
            }
            Integer quantity = item.quantity();
            if (quantity == null || quantity <= 0) {
                throw new BadRequestException("Item quantity must be greater than zero");
            }
            if (quantity > MAX_ITEM_QUANTITY) {
                throw new BadRequestException(
                        "Item quantity must not exceed " + MAX_ITEM_QUANTITY);
            }
            validatedItems.add(new OrderItemInput(item.catalogueItemId(), quantity));
        }

        return new ValidatedOrderInput(input.customerId(), normalizedNotes, validatedItems);
    }

    static String formatOrderNumber(long sequenceNumber) {
        return String.format(Locale.ROOT, "ORD-%06d", sequenceNumber);
    }

    private static String normalizeOptional(String value, String fieldName, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(
                    fieldName + " must not exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    private static Pageable resolvePageable(Pageable pageable) {
        Sort defaultSort = Sort.by(Sort.Direction.DESC, "createdAt");
        if (pageable == null) {
            return PageRequest.of(0, 20, defaultSort);
        }
        if (pageable.getSort().isUnsorted()) {
            return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), defaultSort);
        }
        return pageable;
    }

    private record ValidatedOrderInput(
            UUID customerId, String notes, List<OrderItemInput> items) {}

    private record ResolvedOrderLine(
            CatalogueItem catalogueItem, BigDecimal unitPrice, int quantity) {}

    private record ResolvedOrderLines(
            String currencyCode, BigDecimal totalAmount, List<ResolvedOrderLine> lines) {}

    public record OrderItemInput(UUID catalogueItemId, Integer quantity) {}

    public record CreateOrderInput(UUID customerId, String notes, List<OrderItemInput> items) {}

    public record OrderDetails(SalesOrder order, List<SalesOrderItem> items) {}
}
