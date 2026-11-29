package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the authenticated user's active tenant workspaces.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/workspaces")
public class WorkspaceController {

    private final TenantService tenantService;

    public WorkspaceController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping
    public ResponseEntity<WorkspaceListResponse> listWorkspaces(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        return ResponseEntity.ok(tenantService.listWorkspaces(userId));
    }
}
