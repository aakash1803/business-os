import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, ArrowRight, Building2, Loader2 } from 'lucide-react';
import { Outlet, useLocation, useMatch, useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { clearPendingInvitationToken } from '@/features/team/invitation-token';
import { AccessPage, RenewalNeededScreen } from '@/features/workspaces/AccessScreens';
import { EmployeeOnboardingScreen } from '@/features/workspaces/EmployeeOnboardingScreen';
import {
  pendingInvitationsQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { getErrorMessage } from '@/lib/errors';
import { acceptPendingInvitation } from '@/services/team-service';
import type { WorkspaceListResponse } from '@/types/workspace';

const selectAll = (response: WorkspaceListResponse) => response;

/**
 * Decides whether the signed-in user may see the app. Without that, no other page (and no
 * navigation) is rendered: invited employees onboard, owners pay or enter a code, and employees of
 * a business that is not active are told to ask its owner.
 */
export function OnboardingGate() {
  const { user, logout, refreshUser } = useAuth();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const workspacesQuery = useQuery({
    ...workspacesQueryOptions(user?.sub),
    select: selectAll,
  });
  const { pathname } = useLocation();
  const routeTenantId = useMatch('/workspaces/:tenantId/*')?.params.tenantId;
  const hasNoWorkspace = workspacesQuery.data?.workspaces.length === 0;
  const invitationsQuery = useQuery({
    ...pendingInvitationsQueryOptions(user?.sub),
    enabled: Boolean(user?.sub) && hasNoWorkspace,
  });

  const joinMutation = useMutation({
    mutationFn: acceptPendingInvitation,
    onSuccess: async ({ workspace }) => {
      clearPendingInvitationToken();
      // Wait for the server's view, so the app never shows before the onboarding form.
      await queryClient.refetchQueries({ queryKey: workspacesQueryOptions(user?.sub).queryKey });
      navigate(`/workspaces/${workspace.tenantId}`, { replace: true });
    },
    // The invitation may have been revoked or have expired since it was listed.
    onError: () => void invitationsQuery.refetch(),
  });

  if (workspacesQuery.isPending || (hasNoWorkspace && invitationsQuery.isPending)) {
    return <WorkspaceLoadingState />;
  }

  if (workspacesQuery.isError) {
    // The pages behind the gate render their own error and retry states.
    return <Outlet />;
  }

  if (hasNoWorkspace && invitationsQuery.isError) {
    return (
      <WorkspaceErrorState
        error={invitationsQuery.error}
        onRetry={() =>
          retryWorkspaceQuery(
            invitationsQuery.error,
            () => invitationsQuery.refetch({ cancelRefetch: false }),
            refreshUser,
          )
        }
      />
    );
  }

  const invitation = hasNoWorkspace ? invitationsQuery.data?.[0] : undefined;
  if (!invitation) {
    const {
      workspaces,
      hasUnusedSubscription,
      inactiveTenantIds = [],
      pendingOnboardingTenantIds = [],
    } = workspacesQuery.data;
    const needsToBuy = hasUnusedSubscription === false;
    const isCreating = pathname === '/onboarding';

    // A business is closed while it has no subscription or the employee has not onboarded.
    const closed = workspaces.filter(
      (item) =>
        inactiveTenantIds.includes(item.tenantId) ||
        pendingOnboardingTenantIds.includes(item.tenantId),
    );
    const everyClosed = workspaces.length > 0 && closed.length === workspaces.length;
    const blocked =
      closed.find((item) => item.tenantId === routeTenantId) ??
      (everyClosed && !isCreating
        ? (closed.find((item) => item.role === 'OWNER') ?? closed[0])
        : undefined);

    if (blocked) {
      const others = workspaces.filter((item) => item.tenantId !== blocked.tenantId);
      if (!inactiveTenantIds.includes(blocked.tenantId)) {
        return (
          <EmployeeOnboardingScreen key={blocked.tenantId} business={blocked} others={others} />
        );
      }
      return blocked.role === 'OWNER' ? (
        <AccessPage key={blocked.tenantId} business={blocked} others={others} />
      ) : (
        <RenewalNeededScreen business={blocked} others={others} />
      );
    }

    if (needsToBuy && (workspaces.length === 0 || isCreating)) {
      return <AccessPage others={workspaces} />;
    }

    return <Outlet />;
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-10 text-foreground">
      <Card className="w-full max-w-lg text-center">
        <CardHeader className="space-y-3">
          <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-xl bg-primary/10 text-primary">
            <Building2 className="h-5 w-5" aria-hidden="true" />
          </div>
          <div className="space-y-1">
            <CardTitle className="text-xl">{invitation.tenantName}</CardTitle>
            <CardDescription>You have been invited to join this business.</CardDescription>
          </div>
        </CardHeader>
        <CardContent className="space-y-3">
          {joinMutation.isError && (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-left text-sm text-destructive"
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{getErrorMessage(joinMutation.error, 'Unable to join. Please try again.')}</span>
            </div>
          )}
          <Button
            type="button"
            className="w-full"
            disabled={joinMutation.isPending}
            onClick={() => joinMutation.mutate(invitation.invitationId)}
          >
            {joinMutation.isPending ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                Joining...
              </>
            ) : (
              <>
                Continue
                <ArrowRight className="h-4 w-4" aria-hidden="true" />
              </>
            )}
          </Button>
          <Button type="button" variant="ghost" size="sm" onClick={() => void logout()}>
            Log out
          </Button>
          <p className="text-xs text-muted-foreground">Signed in as {user?.email}</p>
        </CardContent>
      </Card>
    </main>
  );
}
