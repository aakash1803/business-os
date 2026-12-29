import { useQuery } from '@tanstack/react-query';
import { ArrowLeftRight, Building2, CheckCircle2, Layers, ShieldCheck } from 'lucide-react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { CallsCard } from '@/features/leads/TodayPage';
import { featureFlags } from '@/lib/features';
import { useAuth } from '@/features/auth/useAuth';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import {
  findWorkspaceByTenantId,
  formatBusinessType,
  formatTenantRole,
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
    <div className="space-y-8">
      <section className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">{workspace.name}</h1>
            <Badge variant="secondary">{formatBusinessType(workspace.businessType)}</Badge>
            <Badge variant="outline">{formatTenantRole(workspace.role)}</Badge>
          </div>
          <p className="text-sm text-muted-foreground md:text-base">
            Workspace ID: <code className="font-mono text-xs">{workspace.tenantId}</code>
          </p>
        </div>

        {workspaces.length > 1 && (
          <Link
            to="/workspaces"
            className={cn(buttonVariants({ variant: 'outline', size: 'sm' }), 'self-start')}
          >
            <ArrowLeftRight className="h-4 w-4" aria-hidden="true" />
            Switch workspace
          </Link>
        )}
      </section>

      {featureFlags.leads && workspace.role !== 'OWNER' && (
        <section className="space-y-3">
          <h2 className="text-lg font-semibold">Today's tasks</h2>
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
            <CallsCard tenantId={workspace.tenantId} userSub={user?.sub} />
          </div>
        </section>
      )}

      <section className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Business Type</CardTitle>
            <Building2 className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          </CardHeader>
          <CardContent className="space-y-1">
            <div className="text-xl font-semibold">
              {formatBusinessType(workspace.businessType)}
            </div>
            <CardDescription>Configured for this tenant workspace.</CardDescription>
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Your Role</CardTitle>
            <ShieldCheck className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          </CardHeader>
          <CardContent className="space-y-1">
            <div className="text-xl font-semibold">{formatTenantRole(workspace.role)}</div>
            <CardDescription>Active membership permissions for this workspace.</CardDescription>
          </CardContent>
        </Card>

        <Card className="md:col-span-2 lg:col-span-1">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Workspace Shell</CardTitle>
            <Layers className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          </CardHeader>
          <CardContent className="space-y-1">
            <div className="flex items-center gap-2 text-xl font-semibold">
              <CheckCircle2 className="h-5 w-5 text-muted-foreground" aria-hidden="true" />
              Ready
            </div>
            <CardDescription>
              Tenant route resolved explicitly via URL without global session state.
            </CardDescription>
          </CardContent>
        </Card>
      </section>
    </div>
  );
}
