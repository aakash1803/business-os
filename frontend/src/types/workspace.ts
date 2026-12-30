export type BusinessType = 'SALON' | 'TIFFIN' | 'OTHER';

/** OWNER runs the business; STAFF is an employee, who may hold roles the owner defined. */
export type TenantRole = 'OWNER' | 'STAFF';

export type Permission = 'LEADS_VIEW_ALL' | 'LEADS_MANAGE' | 'RECORDS_MANAGE' | 'REVENUE_VIEW' | 'TRAINING_MANAGE' | 'TASKS_ASSIGN';

export interface RoleRef {
  roleId: string;
  name: string;
}

export interface WorkspaceSummary {
  tenantId: string;
  name: string;
  businessType: BusinessType;
  role: TenantRole;
  permissions?: Permission[];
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
  block: string;
  city: string;
  state: string;
  pincode: string;
  phone: string;
}

export interface MyProfile {
  fullName: string;
  email: string;
  role: TenantRole;
  membershipId?: string;
  roles?: RoleRef[];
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

/** Where one person stands in joining a business. */
export interface OnboardingStatus {
  detailsDone: boolean;
  aadhaarDone: boolean;
  /** Null while the owner has not uploaded an NDA. */
  nda: { versionId: string; version: number; fileName: string; signed: boolean } | null;
}

export interface MemberDocuments {
  aadhaar: { fileName: string; uploadedAt: string } | null;
  signatures: Array<{ version: number; typedName: string; signedAt: string; ipAddress: string }>;
}
