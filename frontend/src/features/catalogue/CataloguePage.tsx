import { featureFlags } from '@/lib/features';
import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  Loader2,
  Lock,
  Package,
  Plus,
  RefreshCw,
  Search,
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
} from '@/features/catalogue/catalogue-form';
import {
  catalogueCategoriesQueryOptions,
  catalogueItemsQueryOptions,
  DEFAULT_CATALOGUE_PAGE_SIZE,
  DEFAULT_CATALOGUE_SORT,
  invalidateCatalogueItems,
  invalidateTenantCapabilities,
  tenantCapabilitiesQueryOptions,
} from '@/features/catalogue/catalogue-query';
import { CatalogueCategoriesSection } from '@/features/catalogue/CatalogueCategoriesSection';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import {
  formatBusinessType,
  formatTenantRole,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import {
  updateCatalogueItemAvailability,
  updateCatalogueItemStatus,
} from '@/services/catalogue-service';
import type { AuthUser } from '@/types/auth';
import type {
  CatalogueItem,
  CatalogueItemStatus,
  CatalogueItemType,
} from '@/types/catalogue';
import type { TenantContext } from '@/types/workspace';

export function CataloguePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading catalogue..."
      errorTitle="Unable to load catalogue"
    >
      {(tenantContext, { userSub, refreshUser }) => (
        <CatalogueView
          key={tenantContext.tenantId}
          tenantContext={tenantContext}
          userSub={userSub}
          refreshUser={refreshUser}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

interface CatalogueViewProps {
  tenantContext: TenantContext;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CatalogueView({
  tenantContext,
  userSub,
  refreshUser,
}: CatalogueViewProps) {
  const queryClient = useQueryClient();
  const tenantId = tenantContext.tenantId;
  const canManage = canManageCatalogue(tenantContext.role);
  const canConfigureCapabilities =
    featureFlags.capabilities && canManageCapabilities(tenantContext.role);

  const [page, setPage] = useState(0);
  const [sort, setSort] = useState(DEFAULT_CATALOGUE_SORT);
  const [searchInput, setSearchInput] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [itemTypeFilter, setItemTypeFilter] = useState<'ALL' | CatalogueItemType>('ALL');
  const [categoryFilter, setCategoryFilter] = useState<string>('ALL');
  const [statusFilter, setStatusFilter] = useState<'ALL' | CatalogueItemStatus>('ALL');
  const [confirmStatusItemId, setConfirmStatusItemId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const capabilitiesQuery = useQuery(tenantCapabilitiesQueryOptions(userSub, tenantId));
  const catalogueCapability = capabilitiesQuery.data?.find(
    (item) => item.capability === 'CATALOGUE',
  );
  const catalogueEnabled = Boolean(catalogueCapability?.enabled);

  const categoriesQuery = useQuery(
    catalogueCategoriesQueryOptions(userSub, tenantId, undefined, catalogueEnabled),
  );
  const itemsQuery = useQuery(
    catalogueItemsQueryOptions(
      userSub,
      tenantId,
      {
        page,
        size: DEFAULT_CATALOGUE_PAGE_SIZE,
        sort,
        search: appliedSearch || undefined,
        itemType: itemTypeFilter === 'ALL' ? undefined : itemTypeFilter,
        categoryId: categoryFilter === 'ALL' ? undefined : categoryFilter,
        status: statusFilter === 'ALL' ? undefined : statusFilter,
      },
      catalogueEnabled,
    ),
  );

  const availabilityMutation = useMutation({
    mutationFn: ({ itemId, available }: { itemId: string; available: boolean }) =>
      updateCatalogueItemAvailability(tenantId, itemId, { available }),
    onSuccess: () => {
      setActionError(null);
      invalidateCatalogueItems(queryClient, userSub, tenantId);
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
        'Unable to update availability. Please try again.',
      ).then(setActionError);
    },
  });

  const statusMutation = useMutation({
    mutationFn: ({ itemId, status }: { itemId: string; status: CatalogueItemStatus }) =>
      updateCatalogueItemStatus(tenantId, itemId, { status }),
    onSuccess: () => {
      setConfirmStatusItemId(null);
      setActionError(null);
      invalidateCatalogueItems(queryClient, userSub, tenantId);
    },
    onError: (error) => {
      setConfirmStatusItemId(null);
      if (getErrorStatus(error) === 409) {
        invalidateTenantCapabilities(queryClient, userSub, tenantId);
      }
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update item status. Please try again.',
      ).then(setActionError);
    },
  });

  const categoryNamesById = useMemo(() => {
    const map = new Map<string, string>();
    for (const category of categoriesQuery.data ?? []) {
      map.set(category.id, category.name);
    }
    return map;
  }, [categoriesQuery.data]);

  function handleSearchSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setPage(0);
    setAppliedSearch(searchInput.trim());
  }

  function handleResetFilters() {
    setPage(0);
    setSort(DEFAULT_CATALOGUE_SORT);
    setSearchInput('');
    setAppliedSearch('');
    setItemTypeFilter('ALL');
    setCategoryFilter('ALL');
    setStatusFilter('ALL');
  }

  const hasActiveFilters =
    appliedSearch.length > 0 ||
    itemTypeFilter !== 'ALL' ||
    categoryFilter !== 'ALL' ||
    statusFilter !== 'ALL' ||
    sort !== DEFAULT_CATALOGUE_SORT;

  if (
    capabilitiesQuery.isPending ||
    (capabilitiesQuery.isError && capabilitiesQuery.isFetching)
  ) {
    return (
      <Card>
        <CardContent className="flex items-center gap-3 py-10 text-sm text-slate-600">
          <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
          Checking workspace capabilities...
        </CardContent>
      </Card>
    );
  }

  if (capabilitiesQuery.isError) {
    return (
      <Card role="alert">
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-lg">
            <AlertCircle className="h-5 w-5 text-red-600" aria-hidden="true" />
            Unable to load catalogue
          </CardTitle>
          <CardDescription>
            {getErrorMessage(
              capabilitiesQuery.error,
              'Could not verify whether the Catalogue capability is enabled.',
            )}
          </CardDescription>
        </CardHeader>
        <CardContent>
          <Button
            type="button"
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
    );
  }

  const itemsConflict409 = itemsQuery.isError && getErrorStatus(itemsQuery.error) === 409;
  if (!catalogueEnabled || itemsConflict409) {
    return (
      <Card className="max-w-2xl">
        <CardHeader className="space-y-2">
          <div className="flex items-center gap-2">
            <SlidersHorizontal className="h-5 w-5 text-slate-500" aria-hidden="true" />
            <CardTitle className="text-xl">Catalogue capability is disabled</CardTitle>
          </div>
          <CardDescription>
            Products, services, and categories are not currently active for{' '}
            <span className="font-medium text-slate-900">{tenantContext.name}</span>. Any
            previously saved offerings remain safely preserved until the capability is
            re-enabled.
          </CardDescription>
        </CardHeader>
        <CardContent className="flex flex-wrap items-center gap-3">
          {canConfigureCapabilities ? (
            <Link
              to={`/workspaces/${tenantId}/capabilities`}
              className={buttonVariants({ variant: 'default' })}
            >
              Manage Capabilities
            </Link>
          ) : (
            <p className="text-sm text-slate-600">
              Ask a workspace owner or admin to enable the Catalogue capability in Business
              Capabilities.
            </p>
          )}
        </CardContent>
      </Card>
    );
  }

  const pageData = itemsQuery.data;
  const items: CatalogueItem[] = pageData?.content ?? [];
  const totalPages = pageData?.totalPages ?? 0;
  const totalElements = pageData?.totalElements ?? 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight text-slate-900 md:text-3xl">
              Catalogue
            </h1>
            <Badge variant="secondary">{formatBusinessType(tenantContext.businessType)}</Badge>
            <Badge variant="outline">{formatTenantRole(tenantContext.role)}</Badge>
          </div>
          <p className="text-sm text-slate-600">
            Manage products, services, and categories for{' '}
            <span className="font-medium text-slate-900">{tenantContext.name}</span>.
          </p>
        </div>

        {canManage && (
          <Link
            to={`/workspaces/${tenantId}/catalogue/new`}
            className={buttonVariants({ variant: 'default', size: 'sm' })}
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            Add offering
          </Link>
        )}
      </div>

      {!canManage && (
        <div
          className="flex items-start gap-2.5 rounded-md border border-slate-200 bg-slate-50 p-3 text-sm text-slate-700"
          role="status"
        >
          <Lock className="mt-0.5 h-4 w-4 shrink-0 text-slate-500" aria-hidden="true" />
          <p>
            Read-only view. Owners, admins, and managers can create and update catalogue
            offerings and categories.
          </p>
        </div>
      )}

      {actionError && (
        <div
          className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-700"
          role="alert"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{actionError}</span>
        </div>
      )}

      <Card>
        <CardHeader className="space-y-4">
          <div className="flex flex-col gap-1">
            <CardTitle className="text-lg">Products &amp; Services</CardTitle>
            <CardDescription>
              Filter by type, category, or status, and search by offering name or SKU.
            </CardDescription>
          </div>

          <form
            onSubmit={handleSearchSubmit}
            className="grid grid-cols-1 gap-3 md:grid-cols-12"
            aria-label="Filter catalogue offerings"
          >
            <div className="flex gap-2 md:col-span-4">
              <div className="relative flex-1">
                <Search
                  className="pointer-events-none absolute left-2.5 top-2.5 h-4 w-4 text-slate-400"
                  aria-hidden="true"
                />
                <input
                  type="search"
                  aria-label="Search catalogue"
                  value={searchInput}
                  onChange={(event) => setSearchInput(event.target.value)}
                  placeholder="Search name, SKU, description..."
                  className="h-9 w-full rounded-md border border-slate-300 bg-white pl-8 pr-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
                />
              </div>
              <Button type="submit" size="sm" variant="secondary">
                Search
              </Button>
            </div>

            <div className="md:col-span-2">
              <select
                aria-label="Filter by offering type"
                value={itemTypeFilter}
                onChange={(event) => {
                  setPage(0);
                  setItemTypeFilter(event.target.value as 'ALL' | CatalogueItemType);
                }}
                className="h-9 w-full rounded-md border border-slate-300 bg-white px-2.5 text-sm text-slate-900"
              >
                <option value="ALL">All types</option>
                <option value="PRODUCT">Products</option>
                <option value="SERVICE">Services</option>
              </select>
            </div>

            <div className="md:col-span-2">
              <select
                aria-label="Filter by category"
                value={categoryFilter}
                onChange={(event) => {
                  setPage(0);
                  setCategoryFilter(event.target.value);
                }}
                className="h-9 w-full rounded-md border border-slate-300 bg-white px-2.5 text-sm text-slate-900"
              >
                <option value="ALL">All categories</option>
                {(categoriesQuery.data ?? []).map((category) => (
                  <option key={category.id} value={category.id}>
                    {category.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="md:col-span-2">
              <select
                aria-label="Filter by status"
                value={statusFilter}
                onChange={(event) => {
                  setPage(0);
                  setStatusFilter(event.target.value as 'ALL' | CatalogueItemStatus);
                }}
                className="h-9 w-full rounded-md border border-slate-300 bg-white px-2.5 text-sm text-slate-900"
              >
                <option value="ALL">All statuses</option>
                <option value="ACTIVE">Active</option>
                <option value="INACTIVE">Inactive</option>
              </select>
            </div>

            <div className="md:col-span-2">
              <select
                aria-label="Sort offerings"
                value={sort}
                onChange={(event) => {
                  setPage(0);
                  setSort(event.target.value);
                }}
                className="h-9 w-full rounded-md border border-slate-300 bg-white px-2.5 text-sm text-slate-900"
              >
                <option value="name,asc">Name (A–Z)</option>
                <option value="name,desc">Name (Z–A)</option>
                <option value="priceAmount,asc">Price (Low–High)</option>
                <option value="priceAmount,desc">Price (High–Low)</option>
                <option value="updatedAt,desc">Recently updated</option>
              </select>
            </div>
          </form>

          {hasActiveFilters && (
            <div className="flex items-center justify-between text-xs text-slate-600">
              <span>Showing filtered offerings</span>
              <Button type="button" variant="ghost" size="sm" onClick={handleResetFilters}>
                Reset filters
              </Button>
            </div>
          )}
        </CardHeader>

        <CardContent className="space-y-4">
          {itemsQuery.isPending || (itemsQuery.isError && itemsQuery.isFetching) ? (
            <div className="flex items-center gap-2 py-8 text-sm text-slate-600">
              <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
              Loading catalogue offerings...
            </div>
          ) : itemsQuery.isError ? (
            <div
              className="space-y-3 rounded-md border border-red-200 bg-red-50 p-4 text-sm text-red-700"
              role="alert"
            >
              <p>
                {getErrorMessage(itemsQuery.error, 'Unable to load catalogue offerings.')}
              </p>
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() =>
                  void retryWorkspaceQuery(
                    itemsQuery.error,
                    () => itemsQuery.refetch({ cancelRefetch: false }),
                    refreshUser,
                  )
                }
              >
                <RefreshCw className="h-4 w-4" aria-hidden="true" />
                Retry
              </Button>
            </div>
          ) : items.length === 0 ? (
            <div className="flex flex-col items-center justify-center gap-3 rounded-md border border-dashed border-slate-300 py-10 text-center">
              <Package className="h-8 w-8 text-slate-400" aria-hidden="true" />
              <div className="space-y-1">
                <p className="text-sm font-medium text-slate-900">
                  {hasActiveFilters
                    ? 'No offerings match your current filters'
                    : 'No products or services added yet'}
                </p>
                <p className="text-xs text-slate-600">
                  {hasActiveFilters
                    ? 'Try clearing filters or searching with a different keyword.'
                    : canManage
                      ? 'Add your first product or service offering to start building your catalogue.'
                      : 'No catalogue offerings have been created yet.'}
                </p>
              </div>
              {hasActiveFilters ? (
                <Button type="button" variant="outline" size="sm" onClick={handleResetFilters}>
                  Clear filters
                </Button>
              ) : canManage ? (
                <Link
                  to={`/workspaces/${tenantId}/catalogue/new`}
                  className={buttonVariants({ variant: 'default', size: 'sm' })}
                >
                  <Plus className="h-4 w-4" aria-hidden="true" />
                  Add offering
                </Link>
              ) : null}
            </div>
          ) : (
            <>
              <div className="divide-y divide-slate-200 rounded-md border border-slate-200">
                {items.map((item) => {
                  const categoryName = item.categoryId
                    ? categoryNamesById.get(item.categoryId) ?? 'Category'
                    : 'Uncategorized';
                  const nextStatus: CatalogueItemStatus =
                    item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
                  const isConfirmingStatus = confirmStatusItemId === item.id;

                  return (
                    <div
                      key={item.id}
                      className="flex flex-col gap-3 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
                    >
                      <div className="min-w-0 space-y-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <Link
                            to={`/workspaces/${tenantId}/catalogue/${item.id}`}
                            className="font-medium text-slate-900 hover:underline"
                          >
                            {item.name}
                          </Link>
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

                        <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-slate-600">
                          <span className="font-medium text-slate-800">
                            {formatCataloguePrice(
                              item.priceAmount,
                              item.currencyCode,
                              item.unitLabel,
                            )}
                          </span>
                          <span>{categoryName}</span>
                          {item.itemType === 'PRODUCT' && item.sku && (
                            <span className="text-xs text-slate-500">SKU: {item.sku}</span>
                          )}
                          {item.itemType === 'SERVICE' && item.durationMinutes !== null && (
                            <span className="text-xs text-slate-500">
                              {item.durationMinutes} min
                            </span>
                          )}
                        </div>
                      </div>

                      <div className="flex shrink-0 flex-wrap items-center gap-2">
                        <Link
                          to={`/workspaces/${tenantId}/catalogue/${item.id}`}
                          className={buttonVariants({ variant: 'ghost', size: 'sm' })}
                        >
                          {canManage ? 'View / Edit' : 'View'}
                        </Link>

                        {canManage && (
                          <>
                            <Button
                              type="button"
                              variant="outline"
                              size="sm"
                              disabled={
                                availabilityMutation.isPending || item.status === 'INACTIVE'
                              }
                              onClick={() =>
                                availabilityMutation.mutate({
                                  itemId: item.id,
                                  available: !item.available,
                                })
                              }
                            >
                              {item.available ? 'Mark unavailable' : 'Mark available'}
                            </Button>

                            {isConfirmingStatus ? (
                              <>
                                <Button
                                  type="button"
                                  size="sm"
                                  variant={nextStatus === 'INACTIVE' ? 'destructive' : 'default'}
                                  disabled={statusMutation.isPending}
                                  onClick={() =>
                                    statusMutation.mutate({
                                      itemId: item.id,
                                      status: nextStatus,
                                    })
                                  }
                                >
                                  Confirm
                                </Button>
                                <Button
                                  type="button"
                                  size="sm"
                                  variant="outline"
                                  disabled={statusMutation.isPending}
                                  onClick={() => setConfirmStatusItemId(null)}
                                >
                                  Cancel
                                </Button>
                              </>
                            ) : (
                              <Button
                                type="button"
                                variant="ghost"
                                size="sm"
                                disabled={statusMutation.isPending}
                                onClick={() => setConfirmStatusItemId(item.id)}
                              >
                                {item.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
                              </Button>
                            )}
                          </>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>

              <div className="flex flex-col gap-2 pt-1 text-sm text-slate-600 sm:flex-row sm:items-center sm:justify-between">
                <span>
                  Page {totalPages === 0 ? 0 : page + 1} of {totalPages} · {totalElements}{' '}
                  offering{totalElements === 1 ? '' : 's'}
                </span>
                <div className="flex items-center gap-2">
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    disabled={page === 0}
                    onClick={() => setPage((prev) => Math.max(0, prev - 1))}
                  >
                    Previous
                  </Button>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    disabled={totalPages === 0 || page >= totalPages - 1}
                    onClick={() => setPage((prev) => prev + 1)}
                  >
                    Next
                  </Button>
                </div>
              </div>
            </>
          )}
        </CardContent>
      </Card>

      <CatalogueCategoriesSection
        tenantId={tenantId}
        userSub={userSub}
        canManage={canManage}
        categoriesQuery={categoriesQuery}
        refreshUser={refreshUser}
      />
    </div>
  );
}
