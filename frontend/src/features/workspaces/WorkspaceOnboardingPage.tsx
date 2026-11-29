import { useQuery } from '@tanstack/react-query';
import { Building2, RefreshCw } from 'lucide-react';
import { Navigate } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { resolveWorkspaceRoute, retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';

export function WorkspaceOnboardingPage() {
  const { user, refreshUser } = useAuth();
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));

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

  const resolution = resolveWorkspaceRoute(workspacesQuery.data);
  if (resolution.kind !== 'empty') {
    return <Navigate to={resolution.redirectTo} replace />;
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
            <CardTitle className="text-xl">Create your first business</CardTitle>
            <CardDescription>
              You do not have an active business workspace yet. Create a business to get started
              with Business OS.
            </CardDescription>
          </div>
        </CardHeader>

        <CardContent className="space-y-4">
          <div className="rounded-lg border border-dashed bg-muted/40 p-4 text-sm text-muted-foreground">
            Business creation setup is coming next. Once your business workspace is created, you
            will be taken directly to its dashboard.
          </div>

          <Button
            type="button"
            variant="outline"
            onClick={() => void workspacesQuery.refetch()}
            disabled={workspacesQuery.isFetching}
          >
            <RefreshCw
              className={`h-4 w-4 ${workspacesQuery.isFetching ? 'animate-spin' : ''}`}
              aria-hidden="true"
            />
            Check again
          </Button>
        </CardContent>
      </Card>
    </div>
  );
}
