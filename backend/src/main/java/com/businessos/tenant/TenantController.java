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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for tenant onboarding, workspace context, profile, and configuration.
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

    @PostMapping("/{tenantId}/onboarding")
    public ResponseEntity<Void> completeOnboarding(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CompleteOnboardingRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        tenantService.completeOnboarding(userId, tenantId, request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{tenantId}/context")
    public ResponseEntity<WorkspaceDto> getTenantContext(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.getTenantContext(userId, tenantId));
    }

    @GetMapping("/{tenantId}/me")
    public ResponseEntity<MyProfileResponse> getMyProfile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.getMyProfile(userId, tenantId));
    }

    @GetMapping("/{tenantId}/profile")
    public ResponseEntity<TenantProfileDto> getTenantProfile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.getTenantProfile(userId, tenantId));
    }

    @PutMapping("/{tenantId}/profile")
    public ResponseEntity<TenantProfileDto> updateTenantProfile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody UpdateTenantProfileRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.updateTenantProfile(userId, tenantId, request));
    }

    @GetMapping("/{tenantId}/configuration")
    public ResponseEntity<TenantConfigurationDto> getTenantConfiguration(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.getTenantConfiguration(userId, tenantId));
    }

    @PutMapping("/{tenantId}/configuration")
    public ResponseEntity<TenantConfigurationDto> updateTenantConfiguration(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody UpdateTenantConfigurationRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(
                tenantService.updateTenantConfiguration(userId, tenantId, request));
    }
}
