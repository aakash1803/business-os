import type { QueryClient } from '@tanstack/react-query';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  CreateWorkspaceRequest,
  WorkspaceListResponse,
  WorkspaceSummary,
} from '@/types/workspace';

export const MAX_BUSINESS_NAME_LENGTH = 255;

export interface OnboardingField {
  key: keyof CreateWorkspaceRequest;
  label: string;
  maxLength: number;
  optional?: boolean;
  wide?: boolean;
  autoComplete?: string;
  inputMode?: 'numeric' | 'tel';
  /** Checked after trimming and normalizing. */
  pattern?: RegExp;
  patternMessage?: string;
}

export const ONBOARDING_FIELDS: readonly OnboardingField[] = [
  { key: 'name', label: 'Business name', maxLength: MAX_BUSINESS_NAME_LENGTH, autoComplete: 'organization' },
  { key: 'ownerName', label: 'Owner name', maxLength: 255, autoComplete: 'name' },
  {
    key: 'mobileNumber',
    label: 'Mobile number',
    maxLength: 10,
    autoComplete: 'tel-national',
    inputMode: 'tel',
    pattern: /^[6-9][0-9]{9}$/,
    patternMessage: 'Enter a 10-digit mobile number.',
  },
  { key: 'address', label: 'Business address', maxLength: 255, wide: true, autoComplete: 'street-address' },
  { key: 'city', label: 'City', maxLength: 100, autoComplete: 'address-level2' },
  { key: 'state', label: 'State', maxLength: 100, autoComplete: 'address-level1' },
  {
    key: 'pincode',
    label: 'Pincode',
    maxLength: 6,
    autoComplete: 'postal-code',
    inputMode: 'numeric',
    pattern: /^[1-9][0-9]{5}$/,
    patternMessage: 'Enter a 6-digit pincode.',
  },
  {
    key: 'gstNumber',
    label: 'GST number',
    maxLength: 15,
    optional: true,
    pattern: /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]{3}$/,
    patternMessage: 'Enter a valid 15-character GST number.',
  },
  {
    key: 'panNumber',
    label: 'PAN card number',
    maxLength: 10,
    optional: true,
    pattern: /^[A-Z]{5}[0-9]{4}[A-Z]$/,
    patternMessage: 'Enter a valid PAN, like ABCDE1234F.',
  },
  {
    key: 'aadhaarNumber',
    label: 'Aadhaar card number',
    maxLength: 14,
    optional: true,
    inputMode: 'numeric',
    pattern: /^[0-9]{12}$/,
    patternMessage: 'Enter a 12-digit Aadhaar number.',
  },
];

export type OnboardingValues = Partial<Record<keyof CreateWorkspaceRequest, string>>;
export type OnboardingFieldErrors = OnboardingValues;

export type OnboardingValidationResult =
  | { valid: true; payload: CreateWorkspaceRequest }
  | { valid: false; errors: OnboardingFieldErrors };

function normalize(key: keyof CreateWorkspaceRequest, raw: string): string {
  const value = raw.trim();
  if (key === 'gstNumber' || key === 'panNumber') {
    return value.toUpperCase();
  }
  // Aadhaar is usually written in groups of four.
  return key === 'aadhaarNumber' ? value.replace(/\s+/g, '') : value;
}

export function validateOnboardingForm(input: OnboardingValues): OnboardingValidationResult {
  const errors: OnboardingFieldErrors = {};
  const payload: OnboardingValues = {};

  for (const field of ONBOARDING_FIELDS) {
    const value = normalize(field.key, input[field.key] ?? '');
    if (value === '') {
      if (!field.optional) {
        errors[field.key] = `${field.label} is required.`;
      }
    } else if (field.pattern && !field.pattern.test(value)) {
      errors[field.key] = field.patternMessage;
    } else if (value.length > field.maxLength) {
      errors[field.key] = `${field.label} must not exceed ${field.maxLength} characters.`;
    } else {
      payload[field.key] = value;
    }
  }

  return Object.keys(errors).length > 0
    ? { valid: false, errors }
    : { valid: true, payload: payload as CreateWorkspaceRequest };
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
