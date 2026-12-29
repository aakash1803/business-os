export type BusinessType = 'SALON' | 'TIFFIN' | 'OTHER';

export type TenantRole = 'OWNER' | 'ADMIN' | 'MANAGER' | 'STAFF';

export interface WorkspaceSummary {
  tenantId: string;
  name: string;
  businessType: BusinessType;
  role: TenantRole;
}

export type TenantContext = WorkspaceSummary;

export interface WorkspaceListResponse {
  workspaces: WorkspaceSummary[];
  hasUnusedSubscription?: boolean;
  inactiveTenantIds?: string[];
}

export interface CreateWorkspaceRequest {
  name: string;
  businessType: BusinessType;
}

export interface TenantProfile {
  tenantId: string;
  description: string | null;
  phone: string | null;
  email: string | null;
  website: string | null;
  addressLine1: string | null;
  addressLine2: string | null;
  city: string | null;
  state: string | null;
  postalCode: string | null;
  countryCode: string | null;
}

export interface UpdateTenantProfileRequest {
  description?: string | null;
  phone?: string | null;
  email?: string | null;
  website?: string | null;
  addressLine1?: string | null;
  addressLine2?: string | null;
  city?: string | null;
  state?: string | null;
  postalCode?: string | null;
  countryCode?: string | null;
}

export interface TenantConfiguration {
  tenantId: string;
  preferredLanguage: string;
  timezone: string;
}

export interface UpdateTenantConfigurationRequest {
  preferredLanguage: string;
  timezone: string;
}
