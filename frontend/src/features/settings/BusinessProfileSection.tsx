import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient, type UseQueryResult } from '@tanstack/react-query';
import { AlertCircle, CheckCircle2, Loader2, RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  handleSettingsMutationError,
  PROFILE_FIELD_LIMITS,
  syncProfileCache,
  toProfileFormValues,
  validateProfileForm,
  type ProfileFormErrors,
  type ProfileFormField,
  type ProfileFormValues,
} from '@/features/settings/settings-form';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { updateTenantProfile } from '@/services/workspace-service';
import type { AuthUser } from '@/types/auth';
import type { TenantProfile } from '@/types/workspace';

interface BusinessProfileSectionProps {
  tenantId: string;
  userSub: string | undefined;
  canEdit: boolean;
  profileQuery: UseQueryResult<TenantProfile, unknown>;
  refreshUser: () => Promise<AuthUser | null>;
}

const EMPTY_PROFILE_VALUES: ProfileFormValues = {
  description: '',
  phone: '',
  email: '',
  website: '',
  addressLine1: '',
  addressLine2: '',
  city: '',
  state: '',
  postalCode: '',
  countryCode: '',
};

export function BusinessProfileSection({
  tenantId,
  userSub,
  canEdit,
  profileQuery,
  refreshUser,
}: BusinessProfileSectionProps) {
  const queryClient = useQueryClient();
  const [values, setValues] = useState<ProfileFormValues>(() =>
    profileQuery.data ? toProfileFormValues(profileQuery.data) : EMPTY_PROFILE_VALUES,
  );
  const [isDirty, setIsDirty] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<ProfileFormErrors>({});
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState(false);
  const isSubmittingRef = useRef(false);
  const previousTenantIdRef = useRef(tenantId);

  useEffect(() => {
    if (previousTenantIdRef.current !== tenantId) {
      previousTenantIdRef.current = tenantId;
      setIsDirty(false);
      setFieldErrors({});
      setSaveError(null);
      setSaveSuccess(false);
      setValues(profileQuery.data ? toProfileFormValues(profileQuery.data) : EMPTY_PROFILE_VALUES);
      return;
    }

    if (profileQuery.data !== undefined && !isDirty) {
      setValues(toProfileFormValues(profileQuery.data));
    }
  }, [tenantId, profileQuery.data, isDirty]);

  const profileMutation = useMutation({
    mutationFn: (payload: ReturnType<typeof validateProfileForm> & { valid: true }) =>
      updateTenantProfile(tenantId, payload.payload),
    onSuccess: (updatedProfile) => {
      isSubmittingRef.current = false;
      syncProfileCache(queryClient, userSub, tenantId, updatedProfile);
      setValues(toProfileFormValues(updatedProfile));
      setIsDirty(false);
      setFieldErrors({});
      setSaveError(null);
      setSaveSuccess(true);
    },
    onError: (error) => {
      isSubmittingRef.current = false;
      setSaveSuccess(false);
      void handleSettingsMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to save business profile. Please try again.',
      ).then((message) => {
        setSaveError(message);
      });
    },
  });

  function updateField(field: ProfileFormField, nextValue: string) {
    if (!canEdit) {
      return;
    }
    setIsDirty(true);
    setSaveSuccess(false);
    setSaveError(null);
    setValues((prev) => ({ ...prev, [field]: nextValue }));
    if (fieldErrors[field] !== undefined) {
      setFieldErrors((prev) => ({ ...prev, [field]: undefined }));
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canEdit || isSubmittingRef.current || profileMutation.isPending) {
      return;
    }

    const validation = validateProfileForm(values);
    if (!validation.valid) {
      setFieldErrors(validation.errors);
      setSaveError(null);
      setSaveSuccess(false);
      return;
    }

    isSubmittingRef.current = true;
    setFieldErrors({});
    setSaveError(null);
    setSaveSuccess(false);
    profileMutation.mutate(validation);
  }

  const isLoading =
    profileQuery.isPending || (profileQuery.isError && profileQuery.isFetching);
  const isSubmitting = profileMutation.isPending;

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Business Profile</CardTitle>
        <CardDescription>
          Public contact details and street address for this business workspace.
        </CardDescription>
      </CardHeader>

      <CardContent>
        {isLoading ? (
          <div role="status" aria-live="polite" className="flex items-center gap-2.5 py-6 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading business profile...</span>
          </div>
        ) : profileQuery.isError || profileQuery.data === undefined ? (
          <div role="alert" className="space-y-3 rounded-lg border border-destructive/30 bg-destructive/5 p-4 text-sm">
            <div className="flex items-start gap-2 text-destructive">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>
                {getErrorMessage(
                  profileQuery.error,
                  'Unable to load business profile. Please try again.',
                )}
              </span>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(
                  profileQuery.error,
                  () => profileQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry profile
            </Button>
          </div>
        ) : (
          <form onSubmit={handleSubmit} noValidate className="space-y-5">
            {saveError !== null && (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{saveError}</span>
              </div>
            )}

            {saveSuccess && (
              <div
                role="status"
                aria-live="polite"
                className="flex items-center gap-2 rounded-lg border border-border bg-secondary/60 p-3 text-sm text-foreground"
              >
                <CheckCircle2 className="h-4 w-4 shrink-0" aria-hidden="true" />
                <span>Business profile saved.</span>
              </div>
            )}

            <div className="space-y-2">
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="profile-description" className="text-sm font-medium leading-none">
                  Description
                </label>
                <span className="text-xs text-muted-foreground">
                  {values.description.trim().length}/{PROFILE_FIELD_LIMITS.description}
                </span>
              </div>
              <textarea
                id="profile-description"
                name="description"
                rows={3}
                value={values.description}
                readOnly={!canEdit}
                disabled={isSubmitting}
                aria-invalid={fieldErrors.description !== undefined}
                aria-describedby={
                  fieldErrors.description !== undefined ? 'profile-description-error' : undefined
                }
                placeholder={canEdit ? 'Brief summary of your business services' : undefined}
                onChange={(event) => updateField('description', event.target.value)}
                className={cn(
                  'flex w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs transition-colors placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
                  !canEdit && 'bg-muted/40 text-muted-foreground',
                  fieldErrors.description !== undefined ? 'border-destructive' : 'border-input',
                )}
              />
              {fieldErrors.description !== undefined && (
                <p id="profile-description-error" className="text-xs text-destructive">
                  {fieldErrors.description}
                </p>
              )}
            </div>

            <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
              <ProfileTextField
                id="profile-phone"
                name="phone"
                label="Phone"
                type="tel"
                value={values.phone}
                error={fieldErrors.phone}
                canEdit={canEdit}
                disabled={isSubmitting}
                placeholder={canEdit ? '+1-555-010-9999' : undefined}
                onChange={(nextValue) => updateField('phone', nextValue)}
              />
              <ProfileTextField
                id="profile-email"
                name="email"
                label="Email"
                type="email"
                value={values.email}
                error={fieldErrors.email}
                canEdit={canEdit}
                disabled={isSubmitting}
                placeholder={canEdit ? 'contact@business.com' : undefined}
                onChange={(nextValue) => updateField('email', nextValue)}
              />
              <ProfileTextField
                id="profile-website"
                name="website"
                label="Website"
                type="url"
                value={values.website}
                error={fieldErrors.website}
                canEdit={canEdit}
                disabled={isSubmitting}
                placeholder={canEdit ? 'https://example.com' : undefined}
                onChange={(nextValue) => updateField('website', nextValue)}
              />
            </div>

            <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
              <ProfileTextField
                id="profile-addressLine1"
                name="addressLine1"
                label="Address Line 1"
                value={values.addressLine1}
                error={fieldErrors.addressLine1}
                canEdit={canEdit}
                disabled={isSubmitting}
                placeholder={canEdit ? 'Street address' : undefined}
                onChange={(nextValue) => updateField('addressLine1', nextValue)}
              />
              <ProfileTextField
                id="profile-addressLine2"
                name="addressLine2"
                label="Address Line 2"
                value={values.addressLine2}
                error={fieldErrors.addressLine2}
                canEdit={canEdit}
                disabled={isSubmitting}
                placeholder={canEdit ? 'Suite, floor, or unit' : undefined}
                onChange={(nextValue) => updateField('addressLine2', nextValue)}
              />
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <ProfileTextField
                id="profile-city"
                name="city"
                label="City"
                value={values.city}
                error={fieldErrors.city}
                canEdit={canEdit}
                disabled={isSubmitting}
                onChange={(nextValue) => updateField('city', nextValue)}
              />
              <ProfileTextField
                id="profile-state"
                name="state"
                label="State"
                value={values.state}
                error={fieldErrors.state}
                canEdit={canEdit}
                disabled={isSubmitting}
                onChange={(nextValue) => updateField('state', nextValue)}
              />
              <ProfileTextField
                id="profile-postalCode"
                name="postalCode"
                label="Postal Code"
                value={values.postalCode}
                error={fieldErrors.postalCode}
                canEdit={canEdit}
                disabled={isSubmitting}
                onChange={(nextValue) => updateField('postalCode', nextValue)}
              />
              <ProfileTextField
                id="profile-countryCode"
                name="countryCode"
                label="Country Code"
                value={values.countryCode}
                error={fieldErrors.countryCode}
                canEdit={canEdit}
                disabled={isSubmitting}
                placeholder={canEdit ? 'US' : undefined}
                onChange={(nextValue) => updateField('countryCode', nextValue)}
              />
            </div>

            {canEdit && (
              <div className="flex justify-end">
                <Button type="submit" disabled={isSubmitting}>
                  {isSubmitting ? (
                    <>
                      <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                      Saving profile...
                    </>
                  ) : (
                    'Save profile'
                  )}
                </Button>
              </div>
            )}
          </form>
        )}
      </CardContent>
    </Card>
  );
}

interface ProfileTextFieldProps {
  id: string;
  name: string;
  label: string;
  value: string;
  error: string | undefined;
  canEdit: boolean;
  disabled: boolean;
  type?: 'text' | 'tel' | 'email' | 'url';
  placeholder?: string;
  onChange: (value: string) => void;
}

function ProfileTextField({
  id,
  name,
  label,
  value,
  error,
  canEdit,
  disabled,
  type = 'text',
  placeholder,
  onChange,
}: ProfileTextFieldProps) {
  const errorId = `${id}-error`;
  return (
    <div className="space-y-2">
      <label htmlFor={id} className="text-sm font-medium leading-none">
        {label}
      </label>
      <input
        id={id}
        name={name}
        type={type}
        value={value}
        readOnly={!canEdit}
        disabled={disabled}
        placeholder={placeholder}
        aria-invalid={error !== undefined}
        aria-describedby={error !== undefined ? errorId : undefined}
        onChange={(event) => onChange(event.target.value)}
        className={cn(
          'flex h-10 w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs transition-colors placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
          !canEdit && 'bg-muted/40 text-muted-foreground',
          error !== undefined ? 'border-destructive' : 'border-input',
        )}
      />
      {error !== undefined && (
        <p id={errorId} className="text-xs text-destructive">
          {error}
        </p>
      )}
    </div>
  );
}
