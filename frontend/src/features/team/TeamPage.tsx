import { Lock } from 'lucide-react';
import { useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { canManageTeam } from '@/features/team/team-form';
import { TeamInvitationsSection } from '@/features/team/TeamInvitationsSection';
import { TeamMembersSection } from '@/features/team/TeamMembersSection';
import { formatBusinessType, formatTenantRole } from '@/features/workspaces/workspace-state';

export function TeamPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading team members..."
      errorTitle="Unable to load team management"
    >
      {(context, { userSub, refreshUser }) => {
        const canManage = canManageTeam(context.role);

        return (
          <div className="space-y-6">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
              <div>
                <h1 className="text-2xl font-bold tracking-tight text-slate-900">Team</h1>
                <p className="mt-1 text-sm text-muted-foreground">
                  Manage workspace members, roles, and team invitations for{' '}
                  <span className="font-medium text-slate-900">{context.name}</span>.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Badge variant="outline">{formatBusinessType(context.businessType)}</Badge>
                <Badge variant="secondary">{formatTenantRole(context.role)}</Badge>
              </div>
            </div>

            {!canManage ? (
              <div className="flex items-start gap-2.5 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
                <Lock className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" />
                <span>
                  Read-only access: only workspace owners and admins can invite team members or
                  manage roles and statuses.
                </span>
              </div>
            ) : null}

            <TeamMembersSection
              tenantId={context.tenantId}
              userSub={userSub}
              actorRole={context.role}
              refreshUser={refreshUser}
            />

            {canManage ? (
              <TeamInvitationsSection
                tenantId={context.tenantId}
                userSub={userSub}
                refreshUser={refreshUser}
              />
            ) : null}
          </div>
        );
      }}
    </TenantWorkspaceBoundary>
  );
}
