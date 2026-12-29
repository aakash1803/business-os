import { useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, ArrowLeft, ArrowRight, Building2, Loader2 } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import {
  applyCreatedWorkspaceAndNavigate,
  handleCreateWorkspaceError,
  ONBOARDING_FIELDS,
  validateOnboardingForm,
  type OnboardingFieldErrors,
  type OnboardingValues,
} from '@/features/workspaces/onboarding';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { cn } from '@/lib/utils';
import { createWorkspace } from '@/services/workspace-service';

export function WorkspaceOnboardingPage() {
  const { user, refreshUser } = useAuth();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));

  const [values, setValues] = useState<OnboardingValues>(() => ({ ownerName: user?.name ?? '' }));
  const [fieldErrors, setFieldErrors] = useState<OnboardingFieldErrors>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const isSubmittingRef = useRef(false);

  const createBusinessMutation = useMutation({
    mutationFn: createWorkspace,
    onSuccess: (createdWorkspace) => {
      applyCreatedWorkspaceAndNavigate(queryClient, user?.sub, createdWorkspace, navigate);
    },
    onError: (error) => {
      isSubmittingRef.current = false;
      void handleCreateWorkspaceError(error, refreshUser).then((message) => {
        setSubmitError(message);
      });
    },
  });

  if (workspacesQuery.isPending || (workspacesQuery.isError && workspacesQuery.isFetching)) {
    return <WorkspaceLoadingState />;
  }

  if (workspacesQuery.isError || workspacesQuery.data === undefined) {
    return (
      <WorkspaceErrorState
        error={workspacesQuery.error}
        onRetry={() =>
          retryWorkspaceQuery(
            workspacesQuery.error,
            () => workspacesQuery.refetch({ cancelRefetch: false }),
            refreshUser,
          )
        }
      />
    );
  }

  const hasExistingWorkspaces = workspacesQuery.data.length > 0;
  const isSubmitting = createBusinessMutation.isPending;

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    if (isSubmittingRef.current || createBusinessMutation.isPending) {
      return;
    }

    const validation = validateOnboardingForm(values);
    if (!validation.valid) {
      setFieldErrors(validation.errors);
      setSubmitError(null);
      return;
    }

    isSubmittingRef.current = true;
    setFieldErrors({});
    setSubmitError(null);
    createBusinessMutation.mutate(validation.payload);
  }

  return (
    <div className="flex min-h-[55vh] items-center justify-center">
      <Card className="w-full max-w-2xl">
        <CardHeader className="space-y-3">
          <div className="flex items-center justify-between gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <Building2 className="h-5 w-5" aria-hidden="true" />
            </div>
            <Badge variant="secondary">Onboarding</Badge>
          </div>
          <div className="space-y-1.5">
            <CardTitle className="text-xl">
              {hasExistingWorkspaces ? 'Create a new business' : 'Create your first business'}
            </CardTitle>
            <CardDescription>
              {hasExistingWorkspaces
                ? 'Set up another business workspace under your Business OS account.'
                : 'Set up your business workspace to get started with Business OS.'}
            </CardDescription>
          </div>
        </CardHeader>

        <CardContent>
          <form onSubmit={handleSubmit} noValidate className="space-y-5">
            {submitError !== null && (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{submitError}</span>
              </div>
            )}

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              {ONBOARDING_FIELDS.map((field) => {
                const id = `business-${field.key}`;
                const error = fieldErrors[field.key];
                return (
                  <div key={field.key} className={cn('space-y-1.5', field.wide && 'sm:col-span-2')}>
                    <label htmlFor={id} className="text-sm font-medium leading-none">
                      {field.label}
                      {field.optional && (
                        <span className="font-normal text-muted-foreground"> (optional)</span>
                      )}
                    </label>
                    <input
                      id={id}
                      name={field.key}
                      type="text"
                      inputMode={field.inputMode}
                      autoComplete={field.autoComplete ?? 'off'}
                      maxLength={field.maxLength}
                      value={values[field.key] ?? ''}
                      disabled={isSubmitting}
                      aria-required={!field.optional}
                      aria-invalid={error !== undefined}
                      aria-describedby={error !== undefined ? `${id}-error` : undefined}
                      onChange={(event) => {
                        setValues((prev) => ({ ...prev, [field.key]: event.target.value }));
                        setFieldErrors((prev) => ({ ...prev, [field.key]: undefined }));
                      }}
                      className={cn(
                        'flex h-10 w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
                        error !== undefined ? 'border-destructive' : 'border-input',
                      )}
                    />
                    {error !== undefined && (
                      <p id={`${id}-error`} className="text-xs text-destructive">
                        {error}
                      </p>
                    )}
                  </div>
                );
              })}
            </div>

            <div className="flex flex-col-reverse gap-2 sm:flex-row sm:items-center sm:justify-between">
              {hasExistingWorkspaces ? (
                <Link
                  to="/workspaces"
                  className={cn(
                    buttonVariants({ variant: 'ghost' }),
                    isSubmitting && 'pointer-events-none opacity-50',
                  )}
                >
                  <ArrowLeft className="h-4 w-4" aria-hidden="true" />
                  Back to workspaces
                </Link>
              ) : (
                <span />
              )}

              <Button type="submit" disabled={isSubmitting} className="w-full sm:w-auto">
                {isSubmitting ? (
                  <>
                    <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                    Creating business...
                  </>
                ) : (
                  <>
                    Create business
                    <ArrowRight className="h-4 w-4" aria-hidden="true" />
                  </>
                )}
              </Button>
            </div>
          </form>
        </CardContent>
      </Card>
    </div>
  );
}
