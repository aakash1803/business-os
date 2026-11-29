import { queryOptions } from '@tanstack/react-query';
import { getWorkspaces } from '@/services/workspace-service';
import type { WorkspaceSummary } from '@/types/workspace';

export function workspacesQueryOptions(userSub?: string | null) {
  return queryOptions({
    queryKey: ['workspaces', userSub ?? null] as const,
    queryFn: getWorkspaces,
    enabled: Boolean(userSub),
    select: (response): WorkspaceSummary[] => response.workspaces,
  });
}
