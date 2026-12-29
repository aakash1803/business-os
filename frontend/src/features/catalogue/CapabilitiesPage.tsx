import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  ArrowRight,
  Loader2,
  Lock,
  RefreshCw,
  SlidersHorizontal,
} from 'lucide-react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  canManageCapabilities,
  handleCatalogueMutationError,
} from '@/features/catalogue/catalogue-form';
import {
  invalidateTenantCapabilities,
  tenantCapabilitiesQueryOptions,
} from '@/features/catalogue/catalogue-query';
import { formatAuditTimestamp } from '@/features/customers/customer-state';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import {
  formatBusinessType,
  formatTenantRole,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { updateTenantCapability } from '@/services/catalogue-service';
import type { AuthUser } from '@/types/auth';
import type { BusinessCapability, TenantCapability } from '@/types/catalogue';
import type { TenantContext } from '@/types/workspace';

export function CapabilitiesPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading business capabilities..."
      errorTitle="Unable to load business capabilities"
    >
      {(tenantContext, { userSub, refreshUser }) =>
        canManageCapabilities(tenantContext.role) ? (
          <CapabilitiesView
            key={tenantContext.tenantId}
            tenantContext={tenantContext}
            userSub={userSub}
            refreshUser={refreshUser}
          />
        ) : (
          <Navigate to={`/workspaces/${tenantContext.tenantId}`} replace />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

interface CapabilitiesViewProps {
  tenantContext: TenantContext;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CapabilitiesView({
  tenantContext,
  userSub,
  refreshUser,
}: CapabilitiesViewProps) {
  const queryClient = useQueryClient();
  const tenantId = tenantContext.tenantId;
  const canManage = canManageCapabilities(tenantContext.role);

  const capabilitiesQuery = useQuery(tenantCapabilitiesQueryOptions(userSub, tenantId));

  const [pendingCapability, setPendingCapability] = useState<BusinessCapability | null>(null);
  const [mutationError, setMutationError] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const toggleMutation = useMutation({
    mutationFn: ({
      capability,
      enabled,
    }: {
      capability: BusinessCapability;
      enabled: boolean;
    }) => updateTenantCapability(tenantId, capability, { enabled }),
    onSuccess: (updated) => {
      setPendingCapability(null);
      setMutationError(null);
      setStatusMessage(
        `${updated.label} is now ${updated.enabled ? 'enabled' : 'disabled'}.`,
      );
      invalidateTenantCapabilities(queryClient, userSub, tenantId);
    },
    onError: (error) => {
      setPendingCapability(null);
      setStatusMessage(null);
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update business capability. Please try again.',
      ).then(setMutationError);
    },
  });

  function handleToggle(item: TenantCapability) {
    setMutationError(null);
    setStatusMessage(null);
    setPendingCapability(item.capability);
    toggleMutation.mutate({
      capability: item.capability,
      enabled: !item.enabled,
    });
  }

  const capabilities = capabilitiesQuery.data ?? [];

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <h1 className="text-2xl font-semibold tracking-tight text-slate-900">
              Business Capabilities
            </h1>
            <Badge variant="outline">{formatBusinessType(tenantContext.businessType)}</Badge>
            <Badge variant="secondary">{formatTenantRole(tenantContext.role)}</Badge>
          </div>
          <p className="text-sm text-slate-600">
            Enable or disable optional workspace capabilities for{' '}
            <span className="font-medium text-slate-900">{tenantContext.name}</span>.
          </p>
        </div>
      </div>

      {!canManage && (
        <div
          className="flex items-start gap-2.5 rounded-md border border-slate-200 bg-slate-50 p-3 text-sm text-slate-700"
          role="status"
        >
          <Lock className="mt-0.5 h-4 w-4 shrink-0 text-slate-500" aria-hidden="true" />
          <p>
            Read-only view. Only workspace owners and admins can enable or disable business
            capabilities.
          </p>
        </div>
      )}

      {mutationError && (
        <div
          className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-700"
          role="alert"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{mutationError}</span>
        </div>
      )}

      {statusMessage && (
        <div
          className="rounded-md border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-800"
          role="status"
        >
          {statusMessage}
        </div>
      )}

      {capabilitiesQuery.isPending ||
      (capabilitiesQuery.isError && capabilitiesQuery.isFetching) ? (
        <Card>
          <CardContent className="flex items-center gap-3 py-10 text-sm text-slate-600">
            <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
            Loading workspace capabilities...
          </CardContent>
        </Card>
      ) : capabilitiesQuery.isError ? (
        <Card role="alert">
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-lg">
              <AlertCircle className="h-5 w-5 text-red-600" aria-hidden="true" />
              Failed to load capabilities
            </CardTitle>
            <CardDescription>
              {getErrorMessage(
                capabilitiesQuery.error,
                'Unable to load workspace capabilities right now.',
              )}
            </CardDescription>
          </CardHeader>
          <CardContent>
            <Button
              variant="outline"
              onClick={() =>
                void retryWorkspaceQuery(
                  capabilitiesQuery.error,
                  () => capabilitiesQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry
            </Button>
          </CardContent>
        </Card>
      ) : capabilities.length === 0 ? (
        <Card>
          <CardContent className="py-10 text-center text-sm text-slate-600">
            No capabilities are configured for this platform yet.
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4">
          {capabilities.map((cap) => {
            const isUpdatingThis =
              toggleMutation.isPending && pendingCapability === cap.capability;
            return (
              <Card
                key={cap.capability}
                className={cap.enabled ? 'border-slate-200' : 'border-dashed border-slate-300 bg-slate-50/70'}
              >
                <CardContent className="flex flex-col gap-4 pt-6 sm:flex-row sm:items-start sm:justify-between">
                  <div className="space-y-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <SlidersHorizontal
                        className="h-4 w-4 text-slate-500"
                        aria-hidden="true"
                      />
                      <h2 className="text-base font-semibold text-slate-900">{cap.label}</h2>
                      <Badge
                        variant={cap.enabled ? 'default' : 'outline'}
                        className={
                          cap.enabled
                            ? 'bg-emerald-600 text-white hover:bg-emerald-600'
                            : 'border-slate-300 text-slate-600'
                        }
                      >
                        {cap.enabled ? 'Enabled' : 'Disabled'}
                      </Badge>
                    </div>
                    <p className="text-sm text-slate-600">{cap.description}</p>
                    <p className="text-xs text-slate-500">
                      {cap.updatedAt
                        ? `Last updated: ${formatAuditTimestamp(cap.updatedAt)}`
                        : 'Default state: disabled until enabled by an owner or admin.'}
                    </p>
                  </div>

                  <div className="flex shrink-0 flex-wrap items-center gap-2">
                    {cap.capability === 'CATALOGUE' && cap.enabled && (
                      <Link
                        to={`/workspaces/${tenantId}/catalogue`}
                        className={buttonVariants({ variant: 'outline', size: 'sm' })}
                      >
                        Open Catalogue
                        <ArrowRight className="h-4 w-4" aria-hidden="true" />
                      </Link>
                    )}

                    {canManage && (
                      <Button
                        type="button"
                        variant={cap.enabled ? 'outline' : 'default'}
                        size="sm"
                        disabled={toggleMutation.isPending}
                        onClick={() => handleToggle(cap)}
                      >
                        {isUpdatingThis ? (
                          <>
                            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                            {cap.enabled ? 'Disabling...' : 'Enabling...'}
                          </>
                        ) : cap.enabled ? (
                          'Disable capability'
                        ) : (
                          'Enable capability'
                        )}
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
