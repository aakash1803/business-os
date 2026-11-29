export type BusinessType = 'SALON' | 'TIFFIN' | 'OTHER';

export type TenantRole = 'OWNER' | 'ADMIN' | 'MANAGER' | 'STAFF';

export interface WorkspaceSummary {
  tenantId: string;
  name: string;
  businessType: BusinessType;
  role: TenantRole;
}

export interface WorkspaceListResponse {
  workspaces: WorkspaceSummary[];
}

export interface CreateWorkspaceRequest {
  name: string;
  businessType: BusinessType;
}
