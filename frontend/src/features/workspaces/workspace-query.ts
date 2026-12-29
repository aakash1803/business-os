import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import {
  getTenantConfiguration,
  getTenantContext,
  getTenantProfile,
  getWorkspaces,
} from '@/services/workspace-service';
import { getPendingInvitations } from '@/services/team-service';
import type { WorkspaceSummary } from '@/types/workspace';

export function workspacesQueryOptions(userSub?: string | null) {
  return queryOptions({
    queryKey: ['workspaces', userSub ?? null] as const,
    queryFn: getWorkspaces,
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
    select: (response): WorkspaceSummary[] => response.workspaces,
  });
}

export function pendingInvitationsQueryOptions(userSub?: string | null) {
  return queryOptions({
    queryKey: ['pendingInvitations', userSub ?? null] as const,
    queryFn: getPendingInvitations,
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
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
