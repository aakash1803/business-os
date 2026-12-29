import { getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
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

/** Owners get the create and switch controls; others only a quiet "start your own" link. */
export function ownsABusiness(workspaces: readonly WorkspaceSummary[]): boolean {
  return workspaces.some((workspace) => workspace.role === 'OWNER');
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

const SETTINGS_MANAGER_ROLES = new Set<TenantRole>(['OWNER', 'ADMIN']);

export function canManageTenantSettings(role: TenantRole): boolean {
  return SETTINGS_MANAGER_ROLES.has(role);
}

export function isUnauthorizedApiError(error: unknown): error is ApiError {
  return getErrorStatus(error) === 401;
}

export async function retryWorkspaceQuery(
  error: unknown,
  refetch: () => Promise<unknown>,
  refreshUser: () => Promise<AuthUser | null>,
): Promise<void> {
  if (isUnauthorizedApiError(error)) {
    try {
      const refreshedUser = await refreshUser();
      if (refreshedUser === null) {
        return;
      }
    } catch {
      // AuthContext records and surfaces refresh errors; avoid unhandled rejections.
      return;
    }
  }

  try {
    await refetch();
  } catch {
    // TanStack Query captures and surfaces query errors through query state.
  }
}
