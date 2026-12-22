package com.businessos.order;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.common.BadRequestException;
import com.businessos.common.PageResponse;
import com.businessos.order.OrderService.OrderDetails;
import jakarta.validation.Valid;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for creating, listing, inspecting, and transitioning orders.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/orders")
public class OrderController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "orderNumber",
            "customerNameSnapshot",
            "status",
            "totalAmount",
            "createdAt",
            "updatedAt");

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<OrderSummaryResponse>> listOrders(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Sort sort,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) String search) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Pageable pageable = buildPageable(page, size, sort);
        Page<SalesOrder> orders =
                orderService.listOrders(userId, tenantId, status, customerId, search, pageable);
        return ResponseEntity.ok(PageResponse.from(orders, OrderSummaryResponse::from));
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateOrderRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OrderDetails created = orderService.createOrder(userId, tenantId, request.toServiceInput());
        return ResponseEntity.status(HttpStatus.CREATED).body(OrderResponse.from(created));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderResponse> getOrder(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID orderId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OrderDetails order = orderService.getOrder(userId, tenantId, orderId);
        return ResponseEntity.ok(OrderResponse.from(order));
    }

    @PatchMapping("/{orderId}/status")
    public ResponseEntity<OrderResponse> updateOrderStatus(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OrderDetails updated = orderService.updateOrderStatus(
                userId, tenantId, orderId, request.status(), request.cancellationReason());
        return ResponseEntity.ok(OrderResponse.from(updated));
    }

    private static Pageable buildPageable(int page, int size, Sort sort) {
        if (page < 0) {
            throw new BadRequestException("Page index must be greater than or equal to 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (sort == null || sort.isUnsorted()) {
            return PageRequest.of(page, size);
        }
        for (Sort.Order order : sort) {
            if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort field: " + order.getProperty());
            }
        }
        return PageRequest.of(page, size, sort);
    }
}
