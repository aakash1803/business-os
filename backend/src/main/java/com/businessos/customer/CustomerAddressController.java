package com.businessos.customer;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for managing addresses on a customer.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/customers/{customerId}/addresses")
public class CustomerAddressController {

    private final CustomerAddressService customerAddressService;

    public CustomerAddressController(CustomerAddressService customerAddressService) {
        this.customerAddressService = customerAddressService;
    }

    @GetMapping
    public ResponseEntity<List<CustomerAddressResponse>> listAddresses(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<CustomerAddressResponse> addresses = customerAddressService
                .listAddresses(userId, tenantId, customerId)
                .stream()
                .map(CustomerAddressResponse::from)
                .toList();
        return ResponseEntity.ok(addresses);
    }

    @PostMapping
    public ResponseEntity<CustomerAddressResponse> addAddress(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @Valid @RequestBody CreateCustomerAddressRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerAddress created = customerAddressService.addAddress(
                userId,
                tenantId,
                customerId,
                request.addressType(),
                request.label(),
                request.addressLine1(),
                request.addressLine2(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.countryCode(),
                Boolean.TRUE.equals(request.isPrimary()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CustomerAddressResponse.from(created));
    }

    @PutMapping("/{addressId}")
    public ResponseEntity<CustomerAddressResponse> updateAddress(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @PathVariable UUID addressId,
            @Valid @RequestBody UpdateCustomerAddressRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerAddress updated = customerAddressService.updateAddress(
                userId,
                tenantId,
                customerId,
                addressId,
                request.addressType(),
                request.label(),
                request.addressLine1(),
                request.addressLine2(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.countryCode(),
                Boolean.TRUE.equals(request.isPrimary()));
        return ResponseEntity.ok(CustomerAddressResponse.from(updated));
    }

    @PatchMapping("/{addressId}/primary")
    public ResponseEntity<CustomerAddressResponse> changePrimaryAddress(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @PathVariable UUID addressId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerAddress updated = customerAddressService.changePrimaryAddress(
                userId, tenantId, customerId, addressId);
        return ResponseEntity.ok(CustomerAddressResponse.from(updated));
    }
}
