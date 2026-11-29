package com.businessos.customer;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for managing reusable customer tags and customer-tag assignments.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}")
public class CustomerTagController {

    private final CustomerTagService customerTagService;

    public CustomerTagController(CustomerTagService customerTagService) {
        this.customerTagService = customerTagService;
    }

    @GetMapping("/customer-tags")
    public ResponseEntity<List<CustomerTagResponse>> listTags(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<CustomerTagResponse> tags = customerTagService
                .listTags(userId, tenantId)
                .stream()
                .map(CustomerTagResponse::from)
                .toList();
        return ResponseEntity.ok(tags);
    }

    @PostMapping("/customer-tags")
    public ResponseEntity<CustomerTagResponse> createTag(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateCustomerTagRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerTag created = customerTagService.createTag(
                userId, tenantId, request.name(), request.color());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CustomerTagResponse.from(created));
    }

    @PutMapping("/customer-tags/{tagId}")
    public ResponseEntity<CustomerTagResponse> updateTag(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID tagId,
            @Valid @RequestBody UpdateCustomerTagRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerTag updated = customerTagService.updateTag(
                userId, tenantId, tagId, request.name(), request.color());
        return ResponseEntity.ok(CustomerTagResponse.from(updated));
    }

    @DeleteMapping("/customer-tags/{tagId}")
    public ResponseEntity<Void> deleteTag(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID tagId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        customerTagService.deleteTag(userId, tenantId, tagId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/customers/{customerId}/tags")
    public ResponseEntity<List<CustomerTagResponse>> listCustomerTags(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<CustomerTagResponse> tags = customerTagService
                .listCustomerTags(userId, tenantId, customerId)
                .stream()
                .map(CustomerTagResponse::from)
                .toList();
        return ResponseEntity.ok(tags);
    }

    @PostMapping("/customers/{customerId}/tags")
    public ResponseEntity<CustomerTagResponse> assignTagToCustomer(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @Valid @RequestBody AssignCustomerTagRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerTagMapping mapping = customerTagService.assignTagToCustomer(
                userId, tenantId, customerId, request.tagId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CustomerTagResponse.from(mapping.getTag()));
    }

    @DeleteMapping("/customers/{customerId}/tags/{tagId}")
    public ResponseEntity<Void> removeTagFromCustomer(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @PathVariable UUID tagId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        customerTagService.removeTagFromCustomer(userId, tenantId, customerId, tagId);
        return ResponseEntity.noContent().build();
    }
}
