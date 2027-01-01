import { useQuery } from '@tanstack/react-query';
import { Navigate, useParams } from 'react-router-dom';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { HIDEABLE_SECTIONS, useHiddenSections } from '@/features/settings/ui-settings';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { findWorkspaceByTenantId } from '@/features/workspaces/workspace-state';
import { WorkspaceLoadingState } from '@/features/workspaces/WorkspaceStateScreen';
import { cn } from '@/lib/utils';

export function UiSettingsPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  const { user } = useAuth();
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));
  const [hidden, setShown] = useHiddenSections(tenantId);

  if (workspacesQuery.isPending) {
    return <WorkspaceLoadingState message="Loading UI settings..." />;
  }

  const workspace = findWorkspaceByTenantId(workspacesQuery.data ?? [], tenantId);
  if (workspace?.role !== 'OWNER') {
    return <Navigate to={`/workspaces/${tenantId}`} replace />;
  }

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">UI settings</h1>
      <Card>
        <CardHeader>
          <CardTitle className="text-lg">Menu sections</CardTitle>
          <CardDescription>Applies to this browser only.</CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {HIDEABLE_SECTIONS.map(({ group, label }) => {
            const shown = !hidden.includes(group);
            return (
              <div key={group} className="flex items-center justify-between gap-4">
                <span className="text-sm font-medium">Show {label} section</span>
                <button
                  type="button"
                  role="switch"
                  aria-checked={shown}
                  aria-label={`Show ${label} section`}
                  onClick={() => setShown(group, !shown)}
                  className={cn(
                    'flex h-6 w-11 shrink-0 items-center rounded-full p-0.5 transition-colors',
                    shown ? 'justify-end bg-primary' : 'justify-start bg-muted-foreground/30',
                  )}
                >
                  <span className="h-5 w-5 rounded-full bg-background shadow" />
                </button>
              </div>
            );
          })}
        </CardContent>
      </Card>
    </div>
  );
}
