import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, ArrowRight, CheckCircle2, Layers, Loader2, LogIn, Mail } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import {
  clearPendingInvitationToken,
  extractInvitationTokenFromHash,
  readPendingInvitationToken,
  resolveAndPreserveInvitationToken,
} from '@/features/team/invitation-token';
import { formatDateTimeDisplay, formatInvitationStatus } from '@/features/team/team-form';
import { invalidateAfterInvitationAcceptance } from '@/features/team/team-query';
import { formatTenantRole } from '@/features/workspaces/workspace-state';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { acceptInvitation, inspectInvitation } from '@/services/team-service';
import type { AcceptInvitationResponse } from '@/types/team';

function readInitialToken(): string | null {
  if (typeof window !== 'undefined') {
    const fromHash = extractInvitationTokenFromHash(window.location.hash);
    if (fromHash) {
      return fromHash;
    }
  }
  return readPendingInvitationToken();
}

export function InvitationAcceptPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { user, isLoading: authLoading, isAuthenticated, login, refreshUser } = useAuth();

  const [token, setToken] = useState<string | null>(() => readInitialToken());
  const [acceptedResult, setAcceptedResult] = useState<AcceptInvitationResponse | null>(null);
  const [acceptError, setAcceptError] = useState<string | null>(null);

  useEffect(() => {
    // Capture fragment token into sessionStorage and scrub it from the visible URL immediately.
    const resolved = resolveAndPreserveInvitationToken();
    if (resolved) {
      setToken(resolved);
    }
  }, []);

  const inspectionQuery = useQuery({
    queryKey: ['invitationInspection', token],
    queryFn: () => {
      if (!token) {
        return Promise.reject(new Error('Invitation token is required'));
      }
      return inspectInvitation(token);
    },
    enabled: Boolean(token && !authLoading && !acceptedResult),
    retry: false,
  });

  useEffect(() => {
    if (inspectionQuery.data && inspectionQuery.data.status !== 'PENDING') {
      clearPendingInvitationToken();
    }
  }, [inspectionQuery.data]);

  useEffect(() => {
    if (inspectionQuery.isError) {
      const status = getErrorStatus(inspectionQuery.error);
      if (status === 400 || status === 404) {
        clearPendingInvitationToken();
      }
    }
  }, [inspectionQuery.isError, inspectionQuery.error]);

  const acceptMutation = useMutation({
    mutationFn: (rawToken: string) => acceptInvitation(rawToken),
    onSuccess: (response) => {
      clearPendingInvitationToken();
      setAcceptError(null);
      setAcceptedResult(response);
      invalidateAfterInvitationAcceptance(queryClient, user?.sub, response.workspace.tenantId);
      navigate(`/workspaces/${response.workspace.tenantId}`, { replace: true });
    },
    onError: (error) => {
      const status = getErrorStatus(error);
      if (status === 404 || status === 409) {
        clearPendingInvitationToken();
      }
      if (status === 401) {
        void refreshUser().catch(() => undefined);
        setAcceptError('Your session has expired. Please sign in again to accept.');
        return;
      }
      setAcceptError(
        getErrorMessage(error, 'Unable to accept this invitation. Please try again.'),
      );
    },
  });

  function handleCancel() {
    clearPendingInvitationToken();
    navigate(isAuthenticated ? '/workspaces' : '/login', { replace: true });
  }

  function handleSignInToAccept() {
    login();
  }

  const inspection = inspectionQuery.data;
  const emailMismatch = Boolean(
    inspection &&
      user?.email &&
      user.email.trim().toLowerCase() !== inspection.email.trim().toLowerCase(),
  );

  return (
    <main className="min-h-screen bg-slate-50 px-4 py-10 text-foreground flex items-center justify-center">
      <Card className="w-full max-w-lg">
        <CardHeader className="space-y-3 text-center">
          <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-xl bg-primary text-primary-foreground">
            <Layers className="h-5 w-5" aria-hidden="true" />
          </div>
          <div className="space-y-1">
            <CardTitle className="text-xl">Team Invitation</CardTitle>
            <CardDescription>
              Join a Business OS workspace using your invited email address.
            </CardDescription>
          </div>
        </CardHeader>

        <CardContent className="space-y-5">
          {acceptedResult ? (
            <div className="space-y-4">
              <div
                role="status"
                className="flex items-start gap-2.5 rounded-lg border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-900"
              >
                <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
                <span>
                  You joined <strong>{acceptedResult.workspace.name}</strong> as{' '}
                  {formatTenantRole(acceptedResult.workspace.role)}.
                </span>
              </div>
              <Link
                to={`/workspaces/${acceptedResult.workspace.tenantId}`}
                className={cn(buttonVariants({ className: 'w-full' }))}
              >
                Open workspace
                <ArrowRight className="ml-2 h-4 w-4" />
              </Link>
            </div>
          ) : !token ? (
            <div className="space-y-4">
              <div
                role="alert"
                className="flex items-start gap-2.5 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                <span>
                  No invitation token was found. Please open the full invitation link shared by your
                  workspace owner or admin.
                </span>
              </div>
              <Link to="/" className={cn(buttonVariants({ variant: 'outline', className: 'w-full' }))}>
                Go to Business OS
              </Link>
            </div>
          ) : authLoading || inspectionQuery.isLoading ? (
            <div
              role="status"
              aria-live="polite"
              className="flex items-center justify-center gap-2 py-8 text-sm text-muted-foreground"
            >
              <Loader2 className="h-5 w-5 animate-spin" />
              <span>Checking invitation details...</span>
            </div>
          ) : inspectionQuery.isError ? (
            <div className="space-y-4">
              <div
                role="alert"
                className="flex items-start gap-2.5 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                <span>
                  {getErrorMessage(
                    inspectionQuery.error,
                    'This invitation link is invalid or could not be loaded.',
                  )}
                </span>
              </div>
              <Button type="button" variant="outline" className="w-full" onClick={handleCancel}>
                Back to Business OS
              </Button>
            </div>
          ) : inspection ? (
            <>
              <div className="space-y-3 rounded-lg border border-slate-200 bg-slate-50/70 p-4 text-sm">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted-foreground">Workspace</span>
                  <span className="font-semibold text-slate-900">{inspection.tenantName}</span>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted-foreground">Invited email</span>
                  <span className="font-medium text-slate-900">{inspection.email}</span>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted-foreground">Assigned role</span>
                  <Badge variant="outline">{formatTenantRole(inspection.role)}</Badge>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted-foreground">Status</span>
                  <Badge variant={inspection.status === 'PENDING' ? 'secondary' : 'outline'}>
                    {formatInvitationStatus(inspection.status)}
                  </Badge>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-muted-foreground">Expires</span>
                  <span className="text-xs text-slate-700">
                    {formatDateTimeDisplay(inspection.expiresAt)}
                  </span>
                </div>
              </div>

              {inspection.status !== 'PENDING' ? (
                <div className="space-y-4">
                  <div
                    role="alert"
                    className="flex items-start gap-2.5 rounded-lg border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900"
                  >
                    <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" />
                    <span>
                      {inspection.status === 'EXPIRED'
                        ? 'This invitation has expired. Ask a workspace owner or admin for a new invitation link.'
                        : inspection.status === 'REVOKED'
                          ? 'This invitation has been revoked by a workspace owner or admin.'
                          : 'This invitation has already been accepted.'}
                    </span>
                  </div>
                  <Button type="button" variant="outline" className="w-full" onClick={handleCancel}>
                    Back to Business OS
                  </Button>
                </div>
              ) : !isAuthenticated ? (
                <div className="space-y-4">
                  <div className="flex items-start gap-2.5 rounded-lg border border-blue-200 bg-blue-50 p-4 text-sm text-blue-950">
                    <Mail className="mt-0.5 h-4 w-4 shrink-0 text-blue-700" />
                    <span>
                      Sign in or create your Cognito account with{' '}
                      <strong>{inspection.email}</strong> to accept this invitation.
                    </span>
                  </div>
                  <div className="flex flex-col gap-2 sm:flex-row">
                    <Button
                      type="button"
                      variant="outline"
                      className="sm:flex-1"
                      onClick={handleCancel}
                    >
                      Cancel
                    </Button>
                    <Button type="button" className="sm:flex-1" onClick={handleSignInToAccept}>
                      <LogIn className="mr-2 h-4 w-4" />
                      Sign in with Cognito
                    </Button>
                  </div>
                </div>
              ) : (
                <div className="space-y-4">
                  <div className="rounded-lg border border-slate-200 bg-white px-4 py-3 text-xs text-slate-600">
                    Signed in as <strong className="text-slate-900">{user?.email}</strong>
                  </div>

                  {emailMismatch ? (
                    <div
                      role="alert"
                      className="flex items-start gap-2.5 rounded-lg border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900"
                    >
                      <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" />
                      <span>
                        Your signed-in email ({user?.email}) does not match the invited email (
                        {inspection.email}). Sign in with the invited account to accept.
                      </span>
                    </div>
                  ) : null}

                  {acceptError ? (
                    <div
                      role="alert"
                      className="flex items-start gap-2.5 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900"
                    >
                      <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                      <span>{acceptError}</span>
                    </div>
                  ) : null}

                  <div className="flex flex-col gap-2 sm:flex-row">
                    <Button
                      type="button"
                      variant="outline"
                      disabled={acceptMutation.isPending}
                      className="sm:flex-1"
                      onClick={handleCancel}
                    >
                      Cancel
                    </Button>
                    <Button
                      type="button"
                      disabled={acceptMutation.isPending || emailMismatch}
                      className="sm:flex-1"
                      onClick={() => acceptMutation.mutate(token)}
                    >
                      {acceptMutation.isPending ? (
                        <>
                          <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                          Accepting...
                        </>
                      ) : (
                        <>
                          Accept invitation
                          <ArrowRight className="ml-2 h-4 w-4" />
                        </>
                      )}
                    </Button>
                  </div>
                </div>
              )}
            </>
          ) : null}
        </CardContent>
      </Card>
    </main>
  );
}
