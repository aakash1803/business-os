package com.businessos.customer;

import com.businessos.lead.LeadStatusView;
import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.common.BadRequestException;
import com.businessos.common.PageResponse;
import jakarta.validation.Valid;
import java.util.Set;
import java.util.Map;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for customer CRUD, search/filtering, and status transitions.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/customers")
public class CustomerController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "displayName",
            "firstName",
            "lastName",
            "email",
            "phone",
            "customerType",
            "status",
            "createdAt",
            "updatedAt");

    private final CustomerService customerService;
    private final CustomerAuthorNames authorNames;

    public CustomerController(CustomerService customerService, CustomerAuthorNames authorNames) {
        this.customerService = customerService;
        this.authorNames = authorNames;
    }

    @GetMapping
    public ResponseEntity<PageResponse<CustomerResponse>> listCustomers(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Sort sort,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) CustomerType customerType,
            @RequestParam(required = false) CustomerStatus status,
            @RequestParam(required = false) UUID leadStatusId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Pageable pageable = buildPageable(page, size, sort);
        Page<Customer> customers = leadStatusId == null
                ? customerService.listCustomers(
                        userId, tenantId, customerType, status, search, pageable)
                : customerService.listCustomersByLeadStatus(
                        userId, tenantId, customerType, status, search, leadStatusId, pageable);
        Map<UUID, String> names = authorNames.of(tenantId);
        Map<UUID, LeadStatusView> leadStatuses = authorNames.leadStatuses(
                tenantId, customers.map(Customer::getId).getContent());
        return ResponseEntity.ok(PageResponse.from(
                customers, customer -> CustomerResponse.from(customer, names, leadStatuses)));
    }

    @PostMapping
    public ResponseEntity<CustomerResponse> createCustomer(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateCustomerRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Customer created = customerService.createCustomer(
                userId,
                tenantId,
                request.customerType(),
                request.displayName(),
                request.firstName(),
                request.lastName(),
                request.email(),
                request.phone());
        return ResponseEntity.status(HttpStatus.CREATED).body(CustomerResponse.from(created, authorNames.of(tenantId)));
    }

    @GetMapping("/{customerId}")
    public ResponseEntity<CustomerResponse> getCustomer(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Customer customer = customerService.getCustomer(userId, tenantId, customerId);
        return ResponseEntity.ok(CustomerResponse.from(customer, authorNames.of(tenantId)));
    }

    @PutMapping("/{customerId}")
    public ResponseEntity<CustomerResponse> updateCustomer(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @Valid @RequestBody UpdateCustomerRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Customer updated = customerService.updateCustomer(
                userId,
                tenantId,
                customerId,
                request.customerType(),
                request.displayName(),
                request.firstName(),
                request.lastName(),
                request.email(),
                request.phone());
        return ResponseEntity.ok(CustomerResponse.from(updated, authorNames.of(tenantId)));
    }

    @PatchMapping("/{customerId}/status")
    public ResponseEntity<CustomerResponse> updateCustomerStatus(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @Valid @RequestBody UpdateCustomerStatusRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Customer updated = switch (request.status()) {
            case ACTIVE -> customerService.reactivateCustomer(userId, tenantId, customerId);
            case INACTIVE -> customerService.deactivateCustomer(userId, tenantId, customerId);
        };
        return ResponseEntity.ok(CustomerResponse.from(updated, authorNames.of(tenantId)));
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
