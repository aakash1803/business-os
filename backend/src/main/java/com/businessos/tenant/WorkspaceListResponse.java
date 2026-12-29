package com.businessos.tenant;

import java.util.List;

/**
 * Response envelope for listing the authenticated user's active tenant workspaces.
 */
public record WorkspaceListResponse(List<WorkspaceDto> workspaces, boolean canCreateBusiness) {}
