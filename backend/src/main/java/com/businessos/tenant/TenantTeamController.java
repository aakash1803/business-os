package com.businessos.tenant;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for team member management and team invitations.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}")
public class TenantTeamController {

    private final TenantTeamService tenantTeamService;

    public TenantTeamController(TenantTeamService tenantTeamService) {
        this.tenantTeamService = tenantTeamService;
    }

    @GetMapping("/members")
    public ResponseEntity<List<TenantMemberResponse>> listMembers(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) TenantMembershipStatus status) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<TenantMemberResponse> response = tenantTeamService
                .listMembers(userId, tenantId, status)
                .stream()
                .map(TenantMemberResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/members/{membershipId}")
    public ResponseEntity<TenantMemberResponse> getMember(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(TenantMemberResponse.from(
                tenantTeamService.getMember(userId, tenantId, membershipId)));
    }

    @PutMapping("/members/{membershipId}/details")
    public ResponseEntity<TenantMemberResponse> updateMemberDetails(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId,
            @Valid @RequestBody CompleteOnboardingRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(TenantMemberResponse.from(
                tenantTeamService.updateMemberDetails(userId, tenantId, membershipId, request)));
    }

    @PatchMapping("/members/{membershipId}/role")
    public ResponseEntity<TenantMemberResponse> updateMemberRole(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId,
            @Valid @RequestBody UpdateTenantMemberRoleRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        TenantTeamService.TenantMemberResult updated = tenantTeamService.updateMemberRole(
                userId, tenantId, membershipId, request.role());
        return ResponseEntity.ok(TenantMemberResponse.from(updated));
    }

    @PutMapping("/members/{membershipId}/roles")
    public ResponseEntity<TenantMemberResponse> updateMemberRoles(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId,
            @Valid @RequestBody UpdateTenantMemberRolesRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(TenantMemberResponse.from(tenantTeamService.updateMemberRoles(
                userId, tenantId, membershipId, request.roleIds())));
    }

    @PatchMapping("/members/{membershipId}/status")
    public ResponseEntity<TenantMemberResponse> updateMemberStatus(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId,
            @Valid @RequestBody UpdateTenantMemberStatusRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        TenantTeamService.TenantMemberResult updated = tenantTeamService.updateMemberStatus(
                userId, tenantId, membershipId, request.status());
        return ResponseEntity.ok(TenantMemberResponse.from(updated));
    }

    @GetMapping("/invitations")
    public ResponseEntity<List<TenantInvitationResponse>> listInvitations(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) TenantInvitationStatus status) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<TenantInvitationResponse> response = tenantTeamService
                .listInvitations(userId, tenantId, status)
                .stream()
                .map(TenantInvitationResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/invitations")
    public ResponseEntity<CreateTenantInvitationResponse> createInvitation(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateTenantInvitationRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        TenantTeamService.InvitationCreatedResult created = tenantTeamService.createInvitation(
                userId, tenantId, request.email(), request.roleIds());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CreateTenantInvitationResponse.from(created));
    }

    @PostMapping("/invitations/{invitationId}/revoke")
    public ResponseEntity<TenantInvitationResponse> revokeInvitation(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID invitationId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        TenantTeamService.InvitationSummaryResult revoked =
                tenantTeamService.revokeInvitation(userId, tenantId, invitationId);
        return ResponseEntity.ok(TenantInvitationResponse.from(revoked));
    }
}
