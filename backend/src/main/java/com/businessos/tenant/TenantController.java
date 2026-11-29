package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for tenant workspace onboarding and tenant context validation.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    public ResponseEntity<WorkspaceDto> createTenant(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody CreateTenantRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        WorkspaceDto created = tenantService.createTenant(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{tenantId}/context")
    public ResponseEntity<WorkspaceDto> getTenantContext(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.getTenantContext(userId, tenantId));
    }
}
