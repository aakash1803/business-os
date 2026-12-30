import { featureFlags } from '@/lib/features';
import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  ArrowLeft,
  Loader2,
  Lock,
  Pencil,
  RefreshCw,
  SlidersHorizontal,
} from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { formatCataloguePrice } from '@/features/catalogue/catalogue-currency';
import {
  canManageCapabilities,
  canManageCatalogue,
  formatCatalogueItemStatus,
  formatCatalogueItemType,
  handleCatalogueMutationError,
  toCatalogueItemFormValues,
} from '@/features/catalogue/catalogue-form';
import {
  catalogueCategoriesQueryOptions,
  catalogueItemDetailQueryOptions,
  invalidateTenantCapabilities,
  syncCatalogueItemAfterSave,
  tenantCapabilitiesQueryOptions,
} from '@/features/catalogue/catalogue-query';
import { CatalogueItemForm } from '@/features/catalogue/CatalogueItemForm';
import { formatAuditTimestamp } from '@/features/customers/customer-state';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import {
  updateCatalogueItem,
  updateCatalogueItemAvailability,
  updateCatalogueItemStatus,
} from '@/services/catalogue-service';
import type { AuthUser } from '@/types/auth';
import type {
  CatalogueItem,
  CatalogueItemStatus,
  SaveCatalogueItemRequest,
} from '@/types/catalogue';
import type { TenantContext } from '@/types/workspace';

export function CatalogueItemDetailPage() {
  const { tenantId, itemId } = useParams<{ tenantId: string; itemId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading catalogue offering..."
      errorTitle="Unable to load catalogue offering"
    >
      {(tenantContext, { userSub, refreshUser }) =>
        itemId ? (
          <CatalogueItemDetailView
            key={`${tenantContext.tenantId}:${itemId}`}
            tenantContext={tenantContext}
            itemId={itemId}
            userSub={userSub}
            refreshUser={refreshUser}
          />
        ) : (
          <Card role="alert" className="max-w-md">
            <CardHeader>
              <CardTitle className="text-lg">Offering not specified</CardTitle>
              <CardDescription>Select a product or service from the catalogue.</CardDescription>
            </CardHeader>
            <CardContent>
              <Link
                to={`/workspaces/${tenantContext.tenantId}/catalogue`}
                className={buttonVariants({ variant: 'default' })}
              >
                Back to catalogue
              </Link>
            </CardContent>
          </Card>
        )
      }
    </TenantWorkspaceBoundary>
  );
}

interface CatalogueItemDetailViewProps {
  tenantContext: TenantContext;
  itemId: string;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CatalogueItemDetailView({
  tenantContext,
  itemId,
  userSub,
  refreshUser,
}: CatalogueItemDetailViewProps) {
  const queryClient = useQueryClient();
  const tenantId = tenantContext.tenantId;
  const canManage = canManageCatalogue(tenantContext);
  const canConfigureCapabilities =
    featureFlags.capabilities && canManageCapabilities(tenantContext.role);

  const [isEditing, setIsEditing] = useState(false);
  const [editError, setEditError] = useState<string | null>(null);
  const [statusError, setStatusError] = useState<string | null>(null);
  const [confirmStatusChange, setConfirmStatusChange] = useState(false);

  const capabilitiesQuery = useQuery(tenantCapabilitiesQueryOptions(userSub, tenantId));
  const catalogueEnabled = Boolean(
    capabilitiesQuery.data?.find((item) => item.capability === 'CATALOGUE')?.enabled,
  );

  const detailQuery = useQuery(
    catalogueItemDetailQueryOptions(userSub, tenantId, itemId, catalogueEnabled),
  );
  const categoriesQuery = useQuery(
    catalogueCategoriesQueryOptions(userSub, tenantId, undefined, catalogueEnabled),
  );

  const updateMutation = useMutation({
    mutationFn: (payload: SaveCatalogueItemRequest) =>
      updateCatalogueItem(tenantId, itemId, payload),
    onSuccess: (updated) => {
      syncCatalogueItemAfterSave(queryClient, userSub, tenantId, updated);
      setIsEditing(false);
      setEditError(null);
    },
    onError: (error) => {
      if (getErrorStatus(error) === 409) {
        invalidateTenantCapabilities(queryClient, userSub, tenantId);
      }
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update offering. Please try again.',
      ).then(setEditError);
    },
  });

  const statusMutation = useMutation({
    mutationFn: (status: CatalogueItemStatus) =>
      updateCatalogueItemStatus(tenantId, itemId, { status }),
    onSuccess: (updated) => {
      syncCatalogueItemAfterSave(queryClient, userSub, tenantId, updated);
      setConfirmStatusChange(false);
      setStatusError(null);
    },
    onError: (error) => {
      setConfirmStatusChange(false);
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update offering status. Please try again.',
      ).then(setStatusError);
    },
  });

  const availabilityMutation = useMutation({
    mutationFn: (available: boolean) =>
      updateCatalogueItemAvailability(tenantId, itemId, { available }),
    onSuccess: (updated) => {
      syncCatalogueItemAfterSave(queryClient, userSub, tenantId, updated);
      setStatusError(null);
    },
    onError: (error) => {
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update offering availability. Please try again.',
      ).then(setStatusError);
    },
  });

  const categoryName = useMemo(() => {
    const itemCategoryId = detailQuery.data?.categoryId;
    if (!itemCategoryId) {
      return 'Uncategorized';
    }
    return (
      categoriesQuery.data?.find((category) => category.id === itemCategoryId)?.name ??
      'Assigned category'
    );
  }, [categoriesQuery.data, detailQuery.data?.categoryId]);

  if (
    capabilitiesQuery.isPending ||
    (capabilitiesQuery.isError && capabilitiesQuery.isFetching)
  ) {
    return (
      <Card>
        <CardContent className="flex items-center gap-2 py-8 text-sm text-slate-600">
          <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
          Loading workspace capabilities...
        </CardContent>
      </Card>
    );
  }

  const detailConflict409 = detailQuery.isError && getErrorStatus(detailQuery.error) === 409;
  if (!catalogueEnabled || detailConflict409) {
    return (
      <Card className="max-w-xl">
        <CardHeader className="space-y-2">
          <CardTitle className="flex items-center gap-2 text-lg">
            <SlidersHorizontal className="h-5 w-5 text-slate-500" aria-hidden="true" />
            Catalogue capability is disabled
          </CardTitle>
          <CardDescription>
            Enable the Catalogue capability to view or edit products and services.
          </CardDescription>
        </CardHeader>
        <CardContent className="flex gap-2">
          {canConfigureCapabilities && (
            <Link
              to={`/workspaces/${tenantId}/capabilities`}
              className={buttonVariants({ variant: 'default' })}
            >
              Manage Capabilities
            </Link>
          )}
          <Link
            to={`/workspaces/${tenantId}/catalogue`}
            className={buttonVariants({ variant: 'outline' })}
          >
            Back to catalogue
          </Link>
        </CardContent>
      </Card>
    );
  }

  if (detailQuery.isPending || (detailQuery.isError && detailQuery.isFetching)) {
    return (
      <Card>
        <CardContent className="flex items-center gap-2 py-8 text-sm text-slate-600">
          <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
          Loading offering details...
        </CardContent>
      </Card>
    );
  }

  if (detailQuery.isError || detailQuery.data === undefined) {
    const isNotFound = getErrorStatus(detailQuery.error) === 404;
    return (
      <Card role="alert" className="max-w-lg">
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-lg">
            <AlertCircle className="h-5 w-5 text-red-600" aria-hidden="true" />
            {isNotFound ? 'Offering not found' : 'Unable to load offering'}
          </CardTitle>
          <CardDescription>
            {getErrorMessage(
              detailQuery.error,
              'This catalogue offering could not be loaded.',
            )}
          </CardDescription>
        </CardHeader>
        <CardContent className="flex gap-2">
          {!isNotFound && (
            <Button
              type="button"
              onClick={() =>
                void retryWorkspaceQuery(
                  detailQuery.error,
                  () => detailQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry
            </Button>
          )}
          <Link
            to={`/workspaces/${tenantId}/catalogue`}
            className={buttonVariants({ variant: 'outline' })}
          >
            Back to catalogue
          </Link>
        </CardContent>
      </Card>
    );
  }

  const item: CatalogueItem = detailQuery.data;
  const nextStatus: CatalogueItemStatus = item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-2">
          <Link
            to={`/workspaces/${tenantId}/catalogue`}
            className={buttonVariants({ variant: 'ghost', size: 'sm' })}
          >
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            Back to catalogue
          </Link>

          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight text-slate-900 md:text-3xl">
              {item.name}
            </h1>
            <Badge
              variant="outline"
              className={
                item.itemType === 'PRODUCT'
                  ? 'border-blue-200 bg-blue-50 text-blue-700'
                  : 'border-violet-200 bg-violet-50 text-violet-700'
              }
            >
              {formatCatalogueItemType(item.itemType)}
            </Badge>
            <Badge
              variant={item.status === 'ACTIVE' ? 'default' : 'outline'}
              className={
                item.status === 'ACTIVE'
                  ? 'bg-emerald-600 text-white hover:bg-emerald-600'
                  : 'border-slate-300 text-slate-600'
              }
            >
              {formatCatalogueItemStatus(item.status)}
            </Badge>
            <Badge
              variant="outline"
              className={
                item.available
                  ? 'border-emerald-200 bg-emerald-50 text-emerald-700'
                  : 'border-amber-200 bg-amber-50 text-amber-800'
              }
            >
              {item.available ? 'Available' : 'Unavailable'}
            </Badge>
          </div>
          <p className="text-xs text-slate-500">
            Created {formatAuditTimestamp(item.createdAt)} · Updated{' '}
            {formatAuditTimestamp(item.updatedAt)}
          </p>
        </div>

        {canManage && (
          <div className="flex flex-wrap items-center gap-2">
            <Button
              type="button"
              variant="outline"
              size="sm"
              disabled={availabilityMutation.isPending || item.status === 'INACTIVE'}
              onClick={() => availabilityMutation.mutate(!item.available)}
            >
              {item.available ? 'Mark unavailable' : 'Mark available'}
            </Button>

            {confirmStatusChange ? (
              <div className="flex items-center gap-2 rounded-md border border-slate-200 bg-slate-50 px-3 py-1.5">
                <span className="text-xs text-slate-600">
                  {nextStatus === 'INACTIVE' ? 'Deactivate offering?' : 'Activate offering?'}
                </span>
                <Button
                  type="button"
                  size="sm"
                  variant={nextStatus === 'INACTIVE' ? 'destructive' : 'default'}
                  disabled={statusMutation.isPending}
                  onClick={() => statusMutation.mutate(nextStatus)}
                >
                  Confirm
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  disabled={statusMutation.isPending}
                  onClick={() => setConfirmStatusChange(false)}
                >
                  Cancel
                </Button>
              </div>
            ) : (
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={statusMutation.isPending}
                onClick={() => {
                  setStatusError(null);
                  setConfirmStatusChange(true);
                }}
              >
                {item.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
              </Button>
            )}
          </div>
        )}
      </div>

      {!canManage && (
        <div
          className="flex items-start gap-2.5 rounded-md border border-slate-200 bg-slate-50 p-3 text-sm text-slate-700"
          role="status"
        >
          <Lock className="mt-0.5 h-4 w-4 shrink-0 text-slate-500" aria-hidden="true" />
          <p>Read-only view. Editing this offering needs the permission to manage records.</p>
        </div>
      )}

      {statusError && (
        <div
          className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-700"
          role="alert"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{statusError}</span>
        </div>
      )}

      <Card>
        <CardHeader className="flex flex-col gap-2 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <CardTitle className="text-lg">Offering Details</CardTitle>
            <CardDescription>
              {isEditing
                ? 'Update pricing, category, and offering details.'
                : 'Summary of pricing, classification, and availability.'}
            </CardDescription>
          </div>
          {canManage && !isEditing && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() => {
                setEditError(null);
                setIsEditing(true);
              }}
            >
              <Pencil className="h-4 w-4" aria-hidden="true" />
              Edit details
            </Button>
          )}
        </CardHeader>

        <CardContent>
          {isEditing && canManage ? (
            <CatalogueItemForm
              key={`${item.id}:${item.updatedAt}`}
              initialValues={toCatalogueItemFormValues(item)}
              categories={categoriesQuery.data ?? []}
              isEditing={true}
              isSubmitting={updateMutation.isPending}
              isItemInactive={item.status === 'INACTIVE'}
              serverError={editError}
              submitLabel="Save changes"
              onCancel={() => {
                setEditError(null);
                setIsEditing(false);
              }}
              onSubmit={(payload) => {
                setEditError(null);
                updateMutation.mutate(payload);
              }}
            />
          ) : (
            <dl className="grid gap-4 sm:grid-cols-2">
              <div>
                <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
                  Offering type
                </dt>
                <dd className="mt-1 text-sm text-slate-900">
                  {formatCatalogueItemType(item.itemType)}
                </dd>
              </div>
              <div>
                <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
                  Category
                </dt>
                <dd className="mt-1 text-sm text-slate-900">{categoryName}</dd>
              </div>
              <div>
                <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
                  Price
                </dt>
                <dd className="mt-1 text-sm font-medium text-slate-900">
                  {formatCataloguePrice(item.priceAmount, item.currencyCode, item.unitLabel)}
                </dd>
              </div>
              {item.itemType === 'PRODUCT' ? (
                <div>
                  <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
                    SKU
                  </dt>
                  <dd className="mt-1 text-sm text-slate-900">{item.sku ?? 'Not set'}</dd>
                </div>
              ) : (
                <div>
                  <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
                    Duration
                  </dt>
                  <dd className="mt-1 text-sm text-slate-900">
                    {item.durationMinutes !== null
                      ? `${item.durationMinutes} minutes`
                      : 'Not specified'}
                  </dd>
                </div>
              )}
              <div className="sm:col-span-2">
                <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
                  Description
                </dt>
                <dd className="mt-1 text-sm text-slate-700 whitespace-pre-line">
                  {item.description ?? 'No description provided.'}
                </dd>
              </div>
            </dl>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
