import { Lock } from 'lucide-react';
import { useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { ScheduleExceptionsSection } from '@/features/operating/ScheduleExceptionsSection';
import { WeeklyScheduleSection } from '@/features/operating/WeeklyScheduleSection';
import {
  canManageTenantSettings,
  formatBusinessType,
  formatTenantRole,
} from '@/features/workspaces/workspace-state';

export function OperatingSchedulePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading operating schedule..."
      errorTitle="Unable to load operating schedule"
    >
      {(context, { userSub, refreshUser }) => {
        const canEdit = canManageTenantSettings(context.role);

        return (
          <div className="space-y-6">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
              <div>
                <h1 className="text-2xl font-bold tracking-tight text-slate-900">
                  Operating Schedule
                </h1>
                <p className="mt-1 text-sm text-muted-foreground">
                  Weekly working hours, holidays, and date-specific exceptions for{' '}
                  <span className="font-medium text-slate-900">{context.name}</span>.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Badge variant="outline">{formatBusinessType(context.businessType)}</Badge>
                <Badge variant="secondary">{formatTenantRole(context.role)}</Badge>
              </div>
            </div>

            {!canEdit ? (
              <div className="flex items-start gap-2.5 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
                <Lock className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" />
                <span>
                  Read-only access: only workspace owners and admins can edit weekly operating
                  hours or schedule exceptions.
                </span>
              </div>
            ) : null}

            <WeeklyScheduleSection
              tenantId={context.tenantId}
              userSub={userSub}
              canEdit={canEdit}
              refreshUser={refreshUser}
            />

            <ScheduleExceptionsSection
              tenantId={context.tenantId}
              userSub={userSub}
              canEdit={canEdit}
              refreshUser={refreshUser}
            />
          </div>
        );
      }}
    </TenantWorkspaceBoundary>
  );
}
