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
  pendingOnboardingTenantIds?: string[];
}

export interface CreateWorkspaceRequest {
  name: string;
  ownerName: string;
  mobileNumber: string;
  address: string;
  city: string;
  state: string;
  pincode: string;
  gstNumber?: string;
  panNumber?: string;
  aadhaarNumber?: string;
}

export interface CompleteOnboardingRequest {
  firstName: string;
  lastName: string;
  address: string;
  city: string;
  state: string;
  phone: string;
}

export interface MyProfile {
  fullName: string;
  email: string;
  role: TenantRole;
  phone: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  pincode: string | null;
  joinedAt: string;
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
