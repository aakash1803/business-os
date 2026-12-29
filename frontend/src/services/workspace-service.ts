import { apiFetch } from '@/services/api-client';
import type {
  CompleteOnboardingRequest,
  MyProfile,
  CreateWorkspaceRequest,
  TenantConfiguration,
  TenantContext,
  TenantProfile,
  UpdateTenantConfigurationRequest,
  UpdateTenantProfileRequest,
  WorkspaceListResponse,
  WorkspaceSummary,
} from '@/types/workspace';

export function getWorkspaces(): Promise<WorkspaceListResponse> {
  return apiFetch<WorkspaceListResponse>('/api/workspaces');
}

export function activateSubscription(request: {
  referralCode?: string;
  tenantId?: string;
}): Promise<void> {
  return apiFetch<void>('/api/subscriptions', {
    method: 'POST',
    body: JSON.stringify(request),
  });
}

export function completeEmployeeOnboarding(
  tenantId: string,
  details: CompleteOnboardingRequest,
): Promise<void> {
  return apiFetch<void>(`/api/tenants/${encodeURIComponent(tenantId)}/onboarding`, {
    method: 'POST',
    body: JSON.stringify(details),
  });
}

export function getMyProfile(tenantId: string): Promise<MyProfile> {
  return apiFetch<MyProfile>(`/api/tenants/${encodeURIComponent(tenantId)}/me`);
}

export function createWorkspace(input: CreateWorkspaceRequest): Promise<WorkspaceSummary> {
  const payload: CreateWorkspaceRequest = {
    ownerName: input.ownerName,
    mobileNumber: input.mobileNumber,
    address: input.address,
    city: input.city,
    state: input.state,
    pincode: input.pincode,
    gstNumber: input.gstNumber,
    panNumber: input.panNumber,
    aadhaarNumber: input.aadhaarNumber,
    name: input.name,
  };

  return apiFetch<WorkspaceSummary>('/api/tenants', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function getTenantContext(tenantId: string): Promise<TenantContext> {
  return apiFetch<TenantContext>(`/api/tenants/${encodeURIComponent(tenantId)}/context`);
}

export function getTenantProfile(tenantId: string): Promise<TenantProfile> {
  return apiFetch<TenantProfile>(`/api/tenants/${encodeURIComponent(tenantId)}/profile`);
}

export function updateTenantProfile(
  tenantId: string,
  input: UpdateTenantProfileRequest,
): Promise<TenantProfile> {
  const payload: Required<UpdateTenantProfileRequest> = {
    description: input.description ?? null,
    phone: input.phone ?? null,
    email: input.email ?? null,
    website: input.website ?? null,
    addressLine1: input.addressLine1 ?? null,
    addressLine2: input.addressLine2 ?? null,
    city: input.city ?? null,
    state: input.state ?? null,
    postalCode: input.postalCode ?? null,
    countryCode: input.countryCode ?? null,
  };

  return apiFetch<TenantProfile>(`/api/tenants/${encodeURIComponent(tenantId)}/profile`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}

export function getTenantConfiguration(tenantId: string): Promise<TenantConfiguration> {
  return apiFetch<TenantConfiguration>(
    `/api/tenants/${encodeURIComponent(tenantId)}/configuration`,
  );
}

export function updateTenantConfiguration(
  tenantId: string,
  input: UpdateTenantConfigurationRequest,
): Promise<TenantConfiguration> {
  const payload: UpdateTenantConfigurationRequest = {
    preferredLanguage: input.preferredLanguage,
    timezone: input.timezone,
  };

  return apiFetch<TenantConfiguration>(
    `/api/tenants/${encodeURIComponent(tenantId)}/configuration`,
    {
      method: 'PUT',
      body: JSON.stringify(payload),
    },
  );
}
