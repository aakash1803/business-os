import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import {
  getTenantConfiguration,
  getTenantContext,
  getTenantProfile,
  getWorkspaces,
} from '@/services/workspace-service';
import type { WorkspaceListResponse, WorkspaceSummary } from '@/types/workspace';

/** Employees (members who own no business) are not offered business creation. */
export function selectCanCreateBusiness(response: WorkspaceListResponse): boolean {
  return response.canCreateBusiness !== false;
}

export function workspacesQueryOptions(userSub?: string | null) {
  return queryOptions({
    queryKey: ['workspaces', userSub ?? null] as const,
    queryFn: getWorkspaces,
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
    select: (response): WorkspaceSummary[] => response.workspaces,
  });
}

function tenantScopedQueryOptions<K extends string, TData>(
  scope: K,
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  fetcher: (resolvedTenantId: string) => Promise<TData>,
) {
  return queryOptions({
    queryKey: [scope, userSub ?? null, tenantId ?? null] as const,
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return fetcher(tenantId);
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function tenantContextQueryOptions(
  userSub?: string | null,
  tenantId?: string | null,
) {
  return tenantScopedQueryOptions('tenantContext', userSub, tenantId, getTenantContext);
}

export function tenantProfileQueryOptions(
  userSub?: string | null,
  tenantId?: string | null,
) {
  return tenantScopedQueryOptions('tenantProfile', userSub, tenantId, getTenantProfile);
}

export function tenantConfigurationQueryOptions(
  userSub?: string | null,
  tenantId?: string | null,
) {
  return tenantScopedQueryOptions(
    'tenantConfiguration',
    userSub,
    tenantId,
    getTenantConfiguration,
  );
}
