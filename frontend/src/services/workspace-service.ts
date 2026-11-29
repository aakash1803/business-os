import { apiFetch } from '@/services/api-client';
import type { WorkspaceListResponse } from '@/types/workspace';

export function getWorkspaces(): Promise<WorkspaceListResponse> {
  return apiFetch<WorkspaceListResponse>('/api/workspaces');
}
