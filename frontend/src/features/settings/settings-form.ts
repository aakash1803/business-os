import type { QueryClient } from '@tanstack/react-query';
import {
  tenantConfigurationQueryOptions,
  tenantContextQueryOptions,
  tenantProfileQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  TenantConfiguration,
  TenantProfile,
  UpdateTenantConfigurationRequest,
  UpdateTenantProfileRequest,
} from '@/types/workspace';

export const PROFILE_FIELD_LIMITS = {
  description: 1000,
  phone: 32,
  email: 320,
  website: 512,
  addressLine1: 255,
  addressLine2: 255,
  city: 100,
  state: 100,
  postalCode: 32,
  countryCode: 2,
} as const;

export const CONFIGURATION_FIELD_LIMITS = {
  preferredLanguage: 35,
  timezone: 64,
} as const;

export interface ProfileFormValues {
  description: string;
  phone: string;
  email: string;
  website: string;
  addressLine1: string;
  addressLine2: string;
  city: string;
  state: string;
  postalCode: string;
  countryCode: string;
}

export type ProfileFormField = keyof ProfileFormValues;
export type ProfileFormErrors = Partial<Record<ProfileFormField, string>>;

export interface ConfigurationFormValues {
  preferredLanguage: string;
  timezone: string;
}

export type ConfigurationFormField = keyof ConfigurationFormValues;
export type ConfigurationFormErrors = Partial<Record<ConfigurationFormField, string>>;

export const COMMON_LANGUAGE_SUGGESTIONS: readonly string[] = [
  'en',
  'en-US',
  'en-GB',
  'hi',
  'hi-IN',
  'es',
  'fr',
  'de',
];

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+$/;
const COUNTRY_CODE_PATTERN = /^[A-Za-z]{2}$/;
const LANGUAGE_TAG_PATTERN = /^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$/;

export function toProfileFormValues(profile: TenantProfile): ProfileFormValues {
  return {
    description: profile.description ?? '',
    phone: profile.phone ?? '',
    email: profile.email ?? '',
    website: profile.website ?? '',
    addressLine1: profile.addressLine1 ?? '',
    addressLine2: profile.addressLine2 ?? '',
    city: profile.city ?? '',
    state: profile.state ?? '',
    postalCode: profile.postalCode ?? '',
    countryCode: profile.countryCode ?? '',
  };
}

export function toConfigurationFormValues(
  configuration: TenantConfiguration,
): ConfigurationFormValues {
  return {
    preferredLanguage: configuration.preferredLanguage,
    timezone: configuration.timezone,
  };
}

function normalizeOptionalString(value: string): string | null {
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
}

export function buildUpdateTenantProfilePayload(
  values: ProfileFormValues,
): Required<UpdateTenantProfileRequest> {
  const normalizedCountry = normalizeOptionalString(values.countryCode);

  return {
    description: normalizeOptionalString(values.description),
    phone: normalizeOptionalString(values.phone),
    email: normalizeOptionalString(values.email),
    website: normalizeOptionalString(values.website),
    addressLine1: normalizeOptionalString(values.addressLine1),
    addressLine2: normalizeOptionalString(values.addressLine2),
    city: normalizeOptionalString(values.city),
    state: normalizeOptionalString(values.state),
    postalCode: normalizeOptionalString(values.postalCode),
    countryCode: normalizedCountry !== null ? normalizedCountry.toUpperCase() : null,
  };
}

function isValidHttpUrl(value: string): boolean {
  try {
    const parsed = new URL(value);
    return (
      (parsed.protocol === 'http:' || parsed.protocol === 'https:') &&
      parsed.hostname.trim().length > 0
    );
  } catch {
    return false;
  }
}

function isValidIanaTimezone(value: string): boolean {
  if (value === 'UTC') {
    return true;
  }
  try {
    new Intl.DateTimeFormat(undefined, { timeZone: value });
    return true;
  } catch {
    return false;
  }
}

export function getTimezoneSuggestions(): string[] {
  try {
    const intlWithSupportedValues = Intl as unknown as {
      supportedValuesOf?: (key: string) => string[];
    };
    if (typeof intlWithSupportedValues.supportedValuesOf === 'function') {
      const supported = intlWithSupportedValues.supportedValuesOf('timeZone');
      return supported.includes('UTC') ? supported : ['UTC', ...supported];
    }
  } catch {
    // Fallback below if runtime lacks Intl.supportedValuesOf.
  }
  return ['UTC', 'America/New_York', 'America/Chicago', 'Europe/London', 'Asia/Kolkata'];
}

export function validateProfileForm(
  values: ProfileFormValues,
):
  | { valid: true; payload: Required<UpdateTenantProfileRequest> }
  | { valid: false; errors: ProfileFormErrors } {
  const errors: ProfileFormErrors = {};

  const checkMaxLength = (
    field: ProfileFormField,
    label: string,
    max: number,
  ): string | null => {
    const normalized = normalizeOptionalString(values[field]);
    if (normalized !== null && normalized.length > max) {
      errors[field] = `${label} must not exceed ${max} characters.`;
    }
    return normalized;
  };

  checkMaxLength('description', 'Description', PROFILE_FIELD_LIMITS.description);
  checkMaxLength('phone', 'Phone', PROFILE_FIELD_LIMITS.phone);
  const email = checkMaxLength('email', 'Email', PROFILE_FIELD_LIMITS.email);
  const website = checkMaxLength('website', 'Website', PROFILE_FIELD_LIMITS.website);
  checkMaxLength('addressLine1', 'Address line 1', PROFILE_FIELD_LIMITS.addressLine1);
  checkMaxLength('addressLine2', 'Address line 2', PROFILE_FIELD_LIMITS.addressLine2);
  checkMaxLength('city', 'City', PROFILE_FIELD_LIMITS.city);
  checkMaxLength('state', 'State', PROFILE_FIELD_LIMITS.state);
  checkMaxLength('postalCode', 'Postal code', PROFILE_FIELD_LIMITS.postalCode);

  if (email !== null && errors.email === undefined && !EMAIL_PATTERN.test(email)) {
    errors.email = 'Please enter a valid email address.';
  }

  if (website !== null && errors.website === undefined && !isValidHttpUrl(website)) {
    errors.website = 'Website must be a valid http:// or https:// URL.';
  }

  const countryCode = normalizeOptionalString(values.countryCode);
  if (countryCode !== null && !COUNTRY_CODE_PATTERN.test(countryCode)) {
    errors.countryCode = 'Country code must be a 2-letter ISO code (e.g., US, GB, IN).';
  }

  if (Object.keys(errors).length > 0) {
    return { valid: false, errors };
  }

  return { valid: true, payload: buildUpdateTenantProfilePayload(values) };
}

export function validateConfigurationForm(
  values: ConfigurationFormValues,
):
  | { valid: true; payload: UpdateTenantConfigurationRequest }
  | { valid: false; errors: ConfigurationFormErrors } {
  const errors: ConfigurationFormErrors = {};
  const preferredLanguage = values.preferredLanguage.trim();
  const timezone = values.timezone.trim();

  if (preferredLanguage.length === 0) {
    errors.preferredLanguage = 'Preferred language is required.';
  } else if (preferredLanguage.length > CONFIGURATION_FIELD_LIMITS.preferredLanguage) {
    errors.preferredLanguage = `Preferred language must not exceed ${CONFIGURATION_FIELD_LIMITS.preferredLanguage} characters.`;
  } else if (!LANGUAGE_TAG_PATTERN.test(preferredLanguage)) {
    errors.preferredLanguage = 'Preferred language must be a valid language tag (e.g., en, en-US).';
  }

  if (timezone.length === 0) {
    errors.timezone = 'Timezone is required.';
  } else if (timezone.length > CONFIGURATION_FIELD_LIMITS.timezone) {
    errors.timezone = `Timezone must not exceed ${CONFIGURATION_FIELD_LIMITS.timezone} characters.`;
  } else if (!isValidIanaTimezone(timezone)) {
    errors.timezone = 'Please enter a valid IANA timezone (e.g., UTC, America/New_York).';
  }

  if (Object.keys(errors).length > 0) {
    return { valid: false, errors };
  }

  return {
    valid: true,
    payload: {
      preferredLanguage,
      timezone,
    },
  };
}

export function syncProfileCache(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  updatedProfile: TenantProfile,
): void {
  const key = tenantProfileQueryOptions(userSub, tenantId).queryKey;
  queryClient.setQueryData(key, updatedProfile);
}

export function syncConfigurationCache(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  updatedConfiguration: TenantConfiguration,
): void {
  const key = tenantConfigurationQueryOptions(userSub, tenantId).queryKey;
  queryClient.setQueryData(key, updatedConfiguration);
  void queryClient.invalidateQueries({
    queryKey: ['operatingSchedule', userSub ?? null, tenantId] as const,
  });
}

export function formatSettingsSaveError(error: unknown, fallback: string): string {
  const status = getErrorStatus(error);
  if (status === 401) {
    return 'Your session has expired. Please sign in again.';
  }
  if (status === 403) {
    return getErrorMessage(error, 'You do not have permission to update business settings.');
  }
  if (status === 400) {
    return getErrorMessage(error, 'Please review the entered settings and try again.');
  }
  return getErrorMessage(error, fallback);
}

export async function handleSettingsMutationError(
  error: unknown,
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  refreshUser: () => Promise<AuthUser | null>,
  fallbackMessage: string,
): Promise<string> {
  const status = getErrorStatus(error);
  if (status === 401) {
    try {
      await refreshUser();
    } catch {
      // AuthContext surfaces refresh errors cleanly via ProtectedRoute.
    }
  } else if (status === 403 || status === 404) {
    void queryClient.invalidateQueries({
      queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
    });
    void queryClient.invalidateQueries({
      queryKey: workspacesQueryOptions(userSub).queryKey,
    });
  }

  return formatSettingsSaveError(error, fallbackMessage);
}
