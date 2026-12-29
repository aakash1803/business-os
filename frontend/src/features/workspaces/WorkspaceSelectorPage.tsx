import { useQuery } from '@tanstack/react-query';
import { ArrowRight, Building2, Plus } from 'lucide-react';
import { Link, Navigate } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { buttonVariants } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardFooter,
  CardHeader,
  CardTitle,
} from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import {
  selectCanCreateBusiness,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import {
  formatBusinessType,
  formatTenantRole,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { cn } from '@/lib/utils';

export function WorkspaceSelectorPage() {
  const { user, refreshUser } = useAuth();
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));
  const canCreateQuery = useQuery({
    ...workspacesQueryOptions(user?.sub),
    select: selectCanCreateBusiness,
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

  const workspaces = workspacesQuery.data;
  if (workspaces.length === 0) {
    return <Navigate to="/onboarding" replace />;
  }

  const canCreateBusiness = canCreateQuery.data !== false;
  if (!canCreateBusiness && workspaces.length === 1) {
    return <Navigate to={`/workspaces/${workspaces[0].tenantId}`} replace />;
  }

  return (
    <div className="space-y-6">
      <section className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1">
          <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">Select a workspace</h1>
          <p className="text-sm text-muted-foreground md:text-base">
            Choose which business workspace you want to open.
          </p>
        </div>

        {canCreateBusiness && (
          <Link
            to="/onboarding"
            className={cn(buttonVariants({ variant: 'default' }), 'self-start sm:self-auto')}
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            Create Another Business
          </Link>
        )}
      </section>

      <section
        aria-label="Available workspaces"
        className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3"
      >
        {workspaces.map((workspace) => (
          <Card key={workspace.tenantId} className="flex flex-col justify-between">
            <CardHeader className="space-y-3">
              <div className="flex items-start justify-between gap-2">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary">
                  <Building2 className="h-4 w-4" aria-hidden="true" />
                </div>
                <div className="flex flex-wrap justify-end gap-1.5">
                  <Badge variant="secondary">{formatBusinessType(workspace.businessType)}</Badge>
                  <Badge variant="outline">{formatTenantRole(workspace.role)}</Badge>
                </div>
              </div>
              <div className="space-y-1">
                <CardTitle className="text-lg">{workspace.name}</CardTitle>
                <CardDescription className="truncate font-mono text-xs" title={workspace.tenantId}>
                  {workspace.tenantId}
                </CardDescription>
              </div>
            </CardHeader>

            <CardContent />

            <CardFooter>
              <Link
                to={`/workspaces/${workspace.tenantId}`}
                className={cn(buttonVariants({ variant: 'default' }), 'w-full justify-between')}
              >
                <span>Open workspace</span>
                <ArrowRight className="h-4 w-4" aria-hidden="true" />
              </Link>
            </CardFooter>
          </Card>
        ))}
      </section>
    </div>
  );
}
