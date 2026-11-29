import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { getWorkspaces } from '@/services/workspace-service';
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
