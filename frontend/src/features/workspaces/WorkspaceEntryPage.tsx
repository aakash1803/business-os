import { useQuery } from '@tanstack/react-query';
import { Navigate } from 'react-router-dom';
import { useAuth } from '@/features/auth/useAuth';
import { readPendingInvitationToken } from '@/features/team/invitation-token';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { resolveWorkspaceRoute, retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';

export function WorkspaceEntryPage() {
  const { user, refreshUser } = useAuth();
  const pendingInvitationToken = readPendingInvitationToken();
  const workspacesQuery = useQuery({
    ...workspacesQueryOptions(user?.sub),
    enabled: Boolean(user?.sub) && pendingInvitationToken === null,
  });

  if (pendingInvitationToken !== null) {
    return <Navigate to="/invitations/accept" replace />;
  }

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
  return <Navigate to={resolution.redirectTo} replace />;
}
