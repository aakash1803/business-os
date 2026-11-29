import { apiFetch } from '@/services/api-client';
import type {
  CreateWorkspaceRequest,
  WorkspaceListResponse,
  WorkspaceSummary,
} from '@/types/workspace';

export function getWorkspaces(): Promise<WorkspaceListResponse> {
  return apiFetch<WorkspaceListResponse>('/api/workspaces');
}

export function createWorkspace(input: CreateWorkspaceRequest): Promise<WorkspaceSummary> {
  const payload: CreateWorkspaceRequest = {
    name: input.name,
    businessType: input.businessType,
  };

  return apiFetch<WorkspaceSummary>('/api/tenants', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}
