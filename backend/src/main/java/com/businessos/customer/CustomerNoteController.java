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
 * Tenant-scoped REST endpoints for managing notes attached to a customer.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/customers/{customerId}/notes")
public class CustomerNoteController {

    private final CustomerNoteService customerNoteService;

    public CustomerNoteController(CustomerNoteService customerNoteService) {
        this.customerNoteService = customerNoteService;
    }

    @GetMapping
    public ResponseEntity<List<CustomerNoteResponse>> listNotes(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<CustomerNoteResponse> notes = customerNoteService
                .listNotes(userId, tenantId, customerId)
                .stream()
                .map(CustomerNoteResponse::from)
                .toList();
        return ResponseEntity.ok(notes);
    }

    @PostMapping
    public ResponseEntity<CustomerNoteResponse> createNote(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @Valid @RequestBody CreateCustomerNoteRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerNote created = customerNoteService.createNote(
                userId, tenantId, customerId, request.content());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CustomerNoteResponse.from(created));
    }

    @PutMapping("/{noteId}")
    public ResponseEntity<CustomerNoteResponse> editNote(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @PathVariable UUID noteId,
            @Valid @RequestBody UpdateCustomerNoteRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CustomerNote updated = customerNoteService.editNote(
                userId, tenantId, customerId, noteId, request.content());
        return ResponseEntity.ok(CustomerNoteResponse.from(updated));
    }

    @DeleteMapping("/{noteId}")
    public ResponseEntity<Void> deleteNote(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId,
            @PathVariable UUID noteId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        customerNoteService.deleteNote(userId, tenantId, customerId, noteId);
        return ResponseEntity.noContent().build();
    }
}
