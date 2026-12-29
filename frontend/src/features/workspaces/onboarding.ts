import type { QueryClient } from '@tanstack/react-query';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  BusinessType,
  CreateWorkspaceRequest,
  WorkspaceListResponse,
  WorkspaceSummary,
} from '@/types/workspace';

export const MAX_BUSINESS_NAME_LENGTH = 255;

export interface BusinessTypeOption {
  value: BusinessType;
  label: string;
  description: string;
}

export const BUSINESS_TYPE_OPTIONS: readonly BusinessTypeOption[] = [
  {
    value: 'SALON',
    label: 'Salon',
    description: 'Appointments, stylists, and client visits',
  },
  {
    value: 'TIFFIN',
    label: 'Tiffin',
    description: 'Meal subscriptions, menus, and daily deliveries',
  },
  {
    value: 'OTHER',
    label: 'Other',
    description: 'General service or local business operations',
  },
];

const VALID_BUSINESS_TYPES = new Set<string>(['SALON', 'TIFFIN', 'OTHER']);

export interface OnboardingFieldErrors {
  name?: string;
  businessType?: string;
}

export type OnboardingValidationResult =
  | { valid: true; payload: CreateWorkspaceRequest }
  | { valid: false; errors: OnboardingFieldErrors };

export function validateOnboardingForm(input: {
  name: string;
  businessType: string;
}): OnboardingValidationResult {
  const errors: OnboardingFieldErrors = {};
  const trimmedName = input.name.trim();

  if (trimmedName.length === 0) {
    errors.name = 'Business name is required.';
  } else if (trimmedName.length > MAX_BUSINESS_NAME_LENGTH) {
    errors.name = `Business name must not exceed ${MAX_BUSINESS_NAME_LENGTH} characters.`;
  }

  if (!VALID_BUSINESS_TYPES.has(input.businessType)) {
    errors.businessType = 'Please select a business type.';
  }

  if (errors.name !== undefined || errors.businessType !== undefined) {
    return { valid: false, errors };
  }

  return {
    valid: true,
    payload: {
      name: trimmedName,
      businessType: input.businessType as BusinessType,
    },
  };
}

export function formatCreateBusinessError(error: unknown): string {
  const status = getErrorStatus(error);

  if (status === 401) {
    return 'Your session has expired. Please sign in again.';
  }

  if (status === 403) {
    return getErrorMessage(error, 'You are not authorized to create a business workspace.');
  }

  if (status === 400) {
    return getErrorMessage(error, 'Please verify the business details and try again.');
  }

  return getErrorMessage(
    error,
    'Unable to create your business right now. Please try again.',
  );
}

export function applyCreatedWorkspaceAndNavigate(
  queryClient: QueryClient,
  userSub: string | undefined,
  createdWorkspace: WorkspaceSummary,
  navigate: (to: string, options?: { replace?: boolean }) => void,
): void {
  const queryKey = workspacesQueryOptions(userSub).queryKey;

  queryClient.setQueryData<WorkspaceListResponse>(queryKey, (existing) => {
    if (!existing) {
      return { workspaces: [createdWorkspace] };
    }
    const alreadyExists = existing.workspaces.some(
      (workspace) => workspace.tenantId === createdWorkspace.tenantId,
    );
    if (alreadyExists) {
      return existing;
    }
    return { ...existing, workspaces: [...existing.workspaces, createdWorkspace] };
  });

  void queryClient.invalidateQueries({ queryKey });
  navigate(`/workspaces/${createdWorkspace.tenantId}`, { replace: true });
}

export async function handleCreateWorkspaceError(
  error: unknown,
  refreshUser: () => Promise<AuthUser | null>,
): Promise<string> {
  if (getErrorStatus(error) === 401) {
    try {
      await refreshUser();
    } catch {
      // AuthContext records the refresh error and ProtectedRoute renders recovery UI.
    }
  }
  return formatCreateBusinessError(error);
}
