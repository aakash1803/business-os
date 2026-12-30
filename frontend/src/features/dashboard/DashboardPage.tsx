import { useQuery } from '@tanstack/react-query';
import { ArrowLeftRight } from 'lucide-react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { EmployeeDashboard } from '@/features/dashboard/EmployeeDashboard';
import { OwnerDashboard } from '@/features/dashboard/OwnerDashboard';
import { featureFlags } from '@/lib/features';
import { useAuth } from '@/features/auth/useAuth';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import {
  can,
  findWorkspaceByTenantId,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { cn } from '@/lib/utils';

export function DashboardPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  const { user, refreshUser } = useAuth();
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));

  if (workspacesQuery.isPending || (workspacesQuery.isError && workspacesQuery.isFetching)) {
    return <WorkspaceLoadingState message="Loading workspace..." />;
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

  const workspaces = workspacesQuery.data;
  if (workspaces.length === 0) {
    return <Navigate to="/onboarding" replace />;
  }

  const workspace = findWorkspaceByTenantId(workspaces, tenantId);
  if (workspace === null) {
    return (
      <div className="flex min-h-[50vh] items-center justify-center">
        <Card className="w-full max-w-md" role="alert">
          <CardHeader className="space-y-2">
            <CardTitle className="text-lg">Workspace unavailable</CardTitle>
            <CardDescription>
              This workspace could not be found or you do not have access to it.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <Link to="/" className={buttonVariants({ variant: 'default' })}>
              Back to workspaces
            </Link>
          </CardContent>
        </Card>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {workspaces.length > 1 && (
        <div className="flex justify-end">
          <Link to="/workspaces" className={cn(buttonVariants({ variant: 'outline', size: 'sm' }))}>
            <ArrowLeftRight className="h-4 w-4" aria-hidden="true" />
            Switch workspace
          </Link>
        </div>
      )}

      {featureFlags.leads &&
        (workspace.role === 'OWNER' ||
          can(workspace, 'REVENUE_VIEW') ||
          can(workspace, 'LEADS_VIEW_ALL')) && (
          <OwnerDashboard workspace={workspace} userSub={user?.sub} />
        )}

      {featureFlags.leads && workspace.role !== 'OWNER' && (
        <EmployeeDashboard tenantId={workspace.tenantId} userSub={user?.sub} />
      )}
    </div>
  );
}
