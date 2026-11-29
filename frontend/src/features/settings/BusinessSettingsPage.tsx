import { useQuery } from '@tanstack/react-query';
import { Lock } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { BusinessPreferencesSection } from '@/features/settings/BusinessPreferencesSection';
import { BusinessProfileSection } from '@/features/settings/BusinessProfileSection';
import {
  tenantConfigurationQueryOptions,
  tenantContextQueryOptions,
  tenantProfileQueryOptions,
} from '@/features/workspaces/workspace-query';
import {
  canManageTenantSettings,
  formatBusinessType,
  formatTenantRole,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';

export function BusinessSettingsPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  const { user, refreshUser } = useAuth();

  const contextQuery = useQuery(tenantContextQueryOptions(user?.sub, tenantId));
  const profileQuery = useQuery(tenantProfileQueryOptions(user?.sub, tenantId));
  const configurationQuery = useQuery(tenantConfigurationQueryOptions(user?.sub, tenantId));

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
    return <WorkspaceLoadingState message="Loading business settings..." />;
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
        title="Unable to load business settings"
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

  const tenantContext = contextQuery.data;
  const canEdit = canManageTenantSettings(tenantContext.role);

  return (
    <div className="space-y-6">
      <section className="space-y-1.5">
        <div className="flex flex-wrap items-center gap-2.5">
          <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">Business Settings</h1>
          <Badge variant="secondary">{formatBusinessType(tenantContext.businessType)}</Badge>
          <Badge variant="outline">{formatTenantRole(tenantContext.role)}</Badge>
        </div>
        <p className="text-sm text-muted-foreground md:text-base">
          Manage business profile details and regional preferences for{' '}
          <span className="font-medium text-foreground">{tenantContext.name}</span>.
        </p>
      </section>

      {!canEdit && (
        <div
          role="note"
          className="flex items-start gap-2.5 rounded-lg border bg-muted/40 px-4 py-3 text-sm text-muted-foreground"
        >
          <Lock className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>
            Read-only access: your role ({formatTenantRole(tenantContext.role)}) allows viewing
            business settings, while only Owners and Admins can make changes.
          </span>
        </div>
      )}

      <BusinessProfileSection
        tenantId={tenantContext.tenantId}
        userSub={user?.sub}
        canEdit={canEdit}
        profileQuery={profileQuery}
        refreshUser={refreshUser}
      />

      <BusinessPreferencesSection
        tenantId={tenantContext.tenantId}
        userSub={user?.sub}
        canEdit={canEdit}
        configurationQuery={configurationQuery}
        refreshUser={refreshUser}
      />
    </div>
  );
}
