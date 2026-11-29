import type { ApiError } from '@/types/common';
import type { BusinessType, TenantRole, WorkspaceSummary } from '@/types/workspace';

export type WorkspaceResolution =
  | { kind: 'empty'; redirectTo: '/onboarding' }
  | { kind: 'single'; workspace: WorkspaceSummary; redirectTo: `/workspaces/${string}` }
  | { kind: 'multiple'; redirectTo: '/workspaces' };

export function resolveWorkspaceRoute(
  workspaces: readonly WorkspaceSummary[],
): WorkspaceResolution {
  if (workspaces.length === 0) {
    return { kind: 'empty', redirectTo: '/onboarding' };
  }

  if (workspaces.length === 1) {
    const workspace = workspaces[0];
    return {
      kind: 'single',
      workspace,
      redirectTo: `/workspaces/${workspace.tenantId}`,
    };
  }

  return { kind: 'multiple', redirectTo: '/workspaces' };
}

export function findWorkspaceByTenantId(
  workspaces: readonly WorkspaceSummary[],
  tenantId: string | undefined,
): WorkspaceSummary | null {
  if (!tenantId) {
    return null;
  }
  return workspaces.find((workspace) => workspace.tenantId === tenantId) ?? null;
}

const BUSINESS_TYPE_LABELS: Record<BusinessType, string> = {
  SALON: 'Salon',
  TIFFIN: 'Tiffin',
  OTHER: 'Other',
};

const TENANT_ROLE_LABELS: Record<TenantRole, string> = {
  OWNER: 'Owner',
  ADMIN: 'Admin',
  MANAGER: 'Manager',
  STAFF: 'Staff',
};

export function formatBusinessType(businessType: BusinessType): string {
  return BUSINESS_TYPE_LABELS[businessType];
}

export function formatTenantRole(role: TenantRole): string {
  return TENANT_ROLE_LABELS[role];
}

export function isUnauthorizedApiError(error: unknown): error is ApiError {
  return (
    typeof error === 'object' &&
    error !== null &&
    'status' in error &&
    (error as { status: unknown }).status === 401
  );
}

export async function retryWorkspaceQuery(
  error: unknown,
  refetch: () => Promise<unknown>,
  refreshUser: () => Promise<void>,
): Promise<void> {
  if (isUnauthorizedApiError(error)) {
    await refreshUser();
  }
  await refetch();
}
