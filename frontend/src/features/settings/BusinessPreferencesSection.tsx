import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient, type UseQueryResult } from '@tanstack/react-query';
import { AlertCircle, CheckCircle2, Loader2, RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  COMMON_LANGUAGE_SUGGESTIONS,
  getTimezoneSuggestions,
  handleSettingsMutationError,
  syncConfigurationCache,
  toConfigurationFormValues,
  validateConfigurationForm,
  type ConfigurationFormErrors,
  type ConfigurationFormField,
  type ConfigurationFormValues,
} from '@/features/settings/settings-form';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { updateTenantConfiguration } from '@/services/workspace-service';
import type { AuthUser } from '@/types/auth';
import type { TenantConfiguration } from '@/types/workspace';

interface BusinessPreferencesSectionProps {
  tenantId: string;
  userSub: string | undefined;
  canEdit: boolean;
  configurationQuery: UseQueryResult<TenantConfiguration, unknown>;
  refreshUser: () => Promise<AuthUser | null>;
}

const EMPTY_CONFIG_VALUES: ConfigurationFormValues = {
  preferredLanguage: '',
  timezone: '',
};

export function BusinessPreferencesSection({
  tenantId,
  userSub,
  canEdit,
  configurationQuery,
  refreshUser,
}: BusinessPreferencesSectionProps) {
  const queryClient = useQueryClient();
  const timezoneSuggestions = useMemo(() => getTimezoneSuggestions(), []);
  const [values, setValues] = useState<ConfigurationFormValues>(() =>
    configurationQuery.data
      ? toConfigurationFormValues(configurationQuery.data)
      : EMPTY_CONFIG_VALUES,
  );
  const [isDirty, setIsDirty] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<ConfigurationFormErrors>({});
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
      setValues(
        configurationQuery.data
          ? toConfigurationFormValues(configurationQuery.data)
          : EMPTY_CONFIG_VALUES,
      );
      return;
    }

    if (configurationQuery.data !== undefined && !isDirty) {
      setValues(toConfigurationFormValues(configurationQuery.data));
    }
  }, [tenantId, configurationQuery.data, isDirty]);

  const configurationMutation = useMutation({
    mutationFn: (payload: ReturnType<typeof validateConfigurationForm> & { valid: true }) =>
      updateTenantConfiguration(tenantId, payload.payload),
    onSuccess: (updatedConfiguration) => {
      isSubmittingRef.current = false;
      syncConfigurationCache(queryClient, userSub, tenantId, updatedConfiguration);
      setValues(toConfigurationFormValues(updatedConfiguration));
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
        'Unable to save preferences. Please try again.',
      ).then((message) => {
        setSaveError(message);
      });
    },
  });

  function updateField(field: ConfigurationFormField, nextValue: string) {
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
    if (!canEdit || isSubmittingRef.current || configurationMutation.isPending) {
      return;
    }

    const validation = validateConfigurationForm(values);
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
    configurationMutation.mutate(validation);
  }

  const isLoading =
    configurationQuery.isPending ||
    (configurationQuery.isError && configurationQuery.isFetching);
  const isSubmitting = configurationMutation.isPending;

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Preferences</CardTitle>
        <CardDescription>
          Locale and timezone defaults used across this business workspace.
        </CardDescription>
      </CardHeader>

      <CardContent>
        {isLoading ? (
          <div role="status" aria-live="polite" className="flex items-center gap-2.5 py-6 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading preferences...</span>
          </div>
        ) : configurationQuery.isError || configurationQuery.data === undefined ? (
          <div role="alert" className="space-y-3 rounded-lg border border-destructive/30 bg-destructive/5 p-4 text-sm">
            <div className="flex items-start gap-2 text-destructive">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>
                {getErrorMessage(
                  configurationQuery.error,
                  'Unable to load preferences. Please try again.',
                )}
              </span>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(
                  configurationQuery.error,
                  () => configurationQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry preferences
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
                <span>Preferences saved.</span>
              </div>
            )}

            <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
              <div className="space-y-2">
                <label
                  htmlFor="preferences-preferredLanguage"
                  className="text-sm font-medium leading-none"
                >
                  Preferred Language
                </label>
                <input
                  id="preferences-preferredLanguage"
                  name="preferredLanguage"
                  type="text"
                  list={canEdit ? 'preferred-language-options' : undefined}
                  value={values.preferredLanguage}
                  readOnly={!canEdit}
                  disabled={isSubmitting}
                  placeholder={canEdit ? 'en or en-US' : undefined}
                  aria-invalid={fieldErrors.preferredLanguage !== undefined}
                  aria-describedby={
                    fieldErrors.preferredLanguage !== undefined
                      ? 'preferences-preferredLanguage-error'
                      : undefined
                  }
                  onChange={(event) => updateField('preferredLanguage', event.target.value)}
                  className={cn(
                    'flex h-10 w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs transition-colors placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
                    !canEdit && 'bg-muted/40 text-muted-foreground',
                    fieldErrors.preferredLanguage !== undefined
                      ? 'border-destructive'
                      : 'border-input',
                  )}
                />
                {canEdit && (
                  <datalist id="preferred-language-options">
                    {COMMON_LANGUAGE_SUGGESTIONS.map((tag) => (
                      <option key={tag} value={tag} />
                    ))}
                  </datalist>
                )}
                {fieldErrors.preferredLanguage !== undefined && (
                  <p id="preferences-preferredLanguage-error" className="text-xs text-destructive">
                    {fieldErrors.preferredLanguage}
                  </p>
                )}
              </div>

              <div className="space-y-2">
                <label
                  htmlFor="preferences-timezone"
                  className="text-sm font-medium leading-none"
                >
                  Timezone
                </label>
                <input
                  id="preferences-timezone"
                  name="timezone"
                  type="text"
                  list={canEdit ? 'timezone-options' : undefined}
                  value={values.timezone}
                  readOnly={!canEdit}
                  disabled={isSubmitting}
                  placeholder={canEdit ? 'UTC or America/New_York' : undefined}
                  aria-invalid={fieldErrors.timezone !== undefined}
                  aria-describedby={
                    fieldErrors.timezone !== undefined ? 'preferences-timezone-error' : undefined
                  }
                  onChange={(event) => updateField('timezone', event.target.value)}
                  className={cn(
                    'flex h-10 w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs transition-colors placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
                    !canEdit && 'bg-muted/40 text-muted-foreground',
                    fieldErrors.timezone !== undefined ? 'border-destructive' : 'border-input',
                  )}
                />
                {canEdit && (
                  <datalist id="timezone-options">
                    {timezoneSuggestions.map((zone) => (
                      <option key={zone} value={zone} />
                    ))}
                  </datalist>
                )}
                {fieldErrors.timezone !== undefined && (
                  <p id="preferences-timezone-error" className="text-xs text-destructive">
                    {fieldErrors.timezone}
                  </p>
                )}
              </div>
            </div>

            {canEdit && (
              <div className="flex justify-end">
                <Button type="submit" disabled={isSubmitting}>
                  {isSubmitting ? (
                    <>
                      <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                      Saving preferences...
                    </>
                  ) : (
                    'Save preferences'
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
