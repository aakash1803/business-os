package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for reading and toggling predefined workspace capabilities.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/capabilities")
public class TenantCapabilityController {

    private final TenantCapabilityService tenantCapabilityService;

    public TenantCapabilityController(TenantCapabilityService tenantCapabilityService) {
        this.tenantCapabilityService = tenantCapabilityService;
    }

    @GetMapping
    public ResponseEntity<List<TenantCapabilityResponse>> listCapabilities(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<TenantCapabilityResponse> response = tenantCapabilityService
                .listCapabilities(userId, tenantId)
                .stream()
                .map(TenantCapabilityResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{capability}")
    public ResponseEntity<TenantCapabilityResponse> updateCapability(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable BusinessCapability capability,
            @Valid @RequestBody UpdateTenantCapabilityRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        TenantCapabilityService.CapabilityResult updated = tenantCapabilityService
                .setCapabilityEnabled(userId, tenantId, capability, request.enabled());
        return ResponseEntity.ok(TenantCapabilityResponse.from(updated));
    }
}
