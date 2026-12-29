import { useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, ArrowLeft, ArrowRight, Building2, Loader2 } from 'lucide-react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import {
  applyCreatedWorkspaceAndNavigate,
  BUSINESS_TYPE_OPTIONS,
  handleCreateWorkspaceError,
  MAX_BUSINESS_NAME_LENGTH,
  validateOnboardingForm,
  type OnboardingFieldErrors,
} from '@/features/workspaces/onboarding';
import {
  selectCanCreateBusiness,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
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
  const canCreateQuery = useQuery({
    ...workspacesQueryOptions(user?.sub),
    select: selectCanCreateBusiness,
  });

  const [name, setName] = useState('');
  const [businessType, setBusinessType] = useState('');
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

  if (canCreateQuery.data === false) {
    if (hasExistingWorkspaces) {
      return <Navigate to="/" replace />;
    }
    return (
      <div className="flex min-h-[55vh] items-center justify-center">
        <Card className="w-full max-w-lg text-center">
          <CardHeader className="space-y-1.5">
            <CardTitle className="text-xl">No business access</CardTitle>
            <CardDescription>
              You do not currently have access to a business. Ask the business owner to restore your
              access or send you a new invitation.
            </CardDescription>
          </CardHeader>
        </Card>
      </div>
    );
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    if (isSubmittingRef.current || createBusinessMutation.isPending) {
      return;
    }

    const validation = validateOnboardingForm({ name, businessType });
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
      <Card className="w-full max-w-lg">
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

            <div className="space-y-2">
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="business-name" className="text-sm font-medium leading-none">
                  Business name
                </label>
                <span className="text-xs text-muted-foreground">
                  {name.trim().length}/{MAX_BUSINESS_NAME_LENGTH}
                </span>
              </div>
              <input
                id="business-name"
                name="name"
                type="text"
                autoComplete="organization"
                placeholder="e.g., Glow Studio or Daily Dabba"
                value={name}
                disabled={isSubmitting}
                aria-invalid={fieldErrors.name !== undefined}
                aria-describedby={fieldErrors.name !== undefined ? 'business-name-error' : undefined}
                onChange={(event) => {
                  setName(event.target.value);
                  if (fieldErrors.name !== undefined) {
                    setFieldErrors((prev) => ({ ...prev, name: undefined }));
                  }
                }}
                className={cn(
                  'flex h-10 w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs transition-colors placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
                  fieldErrors.name !== undefined ? 'border-destructive' : 'border-input',
                )}
              />
              {fieldErrors.name !== undefined && (
                <p id="business-name-error" className="text-xs text-destructive">
                  {fieldErrors.name}
                </p>
              )}
            </div>

            <fieldset className="space-y-2" disabled={isSubmitting}>
              <legend className="text-sm font-medium leading-none">Business type</legend>
              <div
                role="radiogroup"
                aria-invalid={fieldErrors.businessType !== undefined}
                aria-describedby={
                  fieldErrors.businessType !== undefined ? 'business-type-error' : undefined
                }
                className="grid grid-cols-1 gap-2.5 sm:grid-cols-3"
              >
                {BUSINESS_TYPE_OPTIONS.map((option) => {
                  const selected = businessType === option.value;
                  return (
                    <label
                      key={option.value}
                      className={cn(
                        'flex cursor-pointer flex-col gap-1 rounded-lg border p-3 text-left transition-colors',
                        selected
                          ? 'border-primary bg-primary/5 ring-1 ring-primary'
                          : 'border-input hover:bg-accent/50',
                        isSubmitting && 'cursor-not-allowed opacity-50',
                      )}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-sm font-medium">{option.label}</span>
                        <input
                          type="radio"
                          name="businessType"
                          value={option.value}
                          checked={selected}
                          onChange={(event) => {
                            setBusinessType(event.target.value);
                            if (fieldErrors.businessType !== undefined) {
                              setFieldErrors((prev) => ({ ...prev, businessType: undefined }));
                            }
                          }}
                          className="h-4 w-4 accent-primary"
                        />
                      </div>
                      <span className="text-xs text-muted-foreground">{option.description}</span>
                    </label>
                  );
                })}
              </div>
              {fieldErrors.businessType !== undefined && (
                <p id="business-type-error" className="text-xs text-destructive">
                  {fieldErrors.businessType}
                </p>
              )}
            </fieldset>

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
