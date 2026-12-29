package com.businessos.tenant;

import java.util.List;
import java.util.UUID;

/**
 * Response envelope for listing the authenticated user's active tenant workspaces.
 */
public record WorkspaceListResponse(List<WorkspaceDto> workspaces,
        boolean hasUnusedSubscription,
        List<UUID> inactiveTenantIds,
        List<UUID> pendingOnboardingTenantIds) {}
