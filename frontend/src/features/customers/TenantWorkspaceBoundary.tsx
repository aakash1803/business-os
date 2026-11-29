import type { ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { tenantContextQueryOptions } from '@/features/workspaces/workspace-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type { TenantContext } from '@/types/workspace';

interface TenantWorkspaceBoundaryProps {
  tenantId: string | undefined;
  loadingMessage: string;
  errorTitle: string;
  children: (
    context: TenantContext,
    helpers: { userSub: string | undefined; refreshUser: () => Promise<AuthUser | null> },
  ) => ReactNode;
}

export function TenantWorkspaceBoundary({
  tenantId,
  loadingMessage,
  errorTitle,
  children,
}: TenantWorkspaceBoundaryProps) {
  const { user, refreshUser } = useAuth();
  const contextQuery = useQuery(tenantContextQueryOptions(user?.sub, tenantId));

  if (!tenantId) {
    return (
      <div className="flex min-h-[50vh] items-center justify-center">
        <Card className="w-full max-w-md" role="alert">
          <CardHeader className="space-y-2">
            <CardTitle className="text-lg">Workspace unavailable</CardTitle>
            <CardDescription>No workspace identifier was specified.</CardDescription>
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

  if (contextQuery.isPending || (contextQuery.isError && contextQuery.isFetching)) {
    return <WorkspaceLoadingState message={loadingMessage} />;
  }

  if (contextQuery.isError || contextQuery.data === undefined) {
    const status = getErrorStatus(contextQuery.error);
    if (status === 403 || status === 404) {
      return (
        <div className="flex min-h-[50vh] items-center justify-center">
          <Card className="w-full max-w-md" role="alert">
            <CardHeader className="space-y-2">
              <CardTitle className="text-lg">Workspace unavailable</CardTitle>
              <CardDescription>
                {getErrorMessage(
                  contextQuery.error,
                  'This workspace could not be found or you do not have access to it.',
                )}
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
      <WorkspaceErrorState
        title={errorTitle}
        error={contextQuery.error}
        onRetry={() =>
          retryWorkspaceQuery(
            contextQuery.error,
            () => contextQuery.refetch({ cancelRefetch: false }),
            refreshUser,
          )
        }
      />
    );
  }

  return <>{children(contextQuery.data, { userSub: user?.sub, refreshUser })}</>;
}
