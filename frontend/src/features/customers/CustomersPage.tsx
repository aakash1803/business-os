import { leadStatusesQueryOptions } from '@/features/leads/lead-status-api';
import { featureFlags } from '@/lib/features';
import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  ChevronLeft,
  ChevronRight,
  Loader2,
  Plus,
  RefreshCw,
  Search,
  Tag,
  Users,
} from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { handleCustomerMutationError } from '@/features/customers/customer-form';
import {
  customersListQueryOptions,
  DEFAULT_CUSTOMER_PAGE_SIZE,
  DEFAULT_CUSTOMER_SORT,
  syncCustomerAfterSave,
} from '@/features/customers/customer-query';
import {
  canManageCustomerStatus,
  formatCustomerStatus,
  formatCustomerType,
} from '@/features/customers/customer-state';
import { CustomerTagCatalogSection } from '@/features/customers/CustomerTagCatalogSection';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import {
  formatBusinessType,
  formatTenantRole,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import { StatusBadge } from '@/features/leads/StatusBadge';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { updateCustomerStatus } from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';
import type { Customer, CustomerStatus, CustomerType } from '@/types/customer';
import type { TenantContext } from '@/types/workspace';

export function CustomersPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading customers..."
      errorTitle="Unable to load customers"
    >
      {(tenantContext, { userSub, refreshUser }) => (
        <CustomersWorkspaceView
          key={tenantContext.tenantId}
          tenantContext={tenantContext}
          userSub={userSub}
          refreshUser={refreshUser}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

interface CustomersWorkspaceViewProps {
  tenantContext: TenantContext;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CustomersWorkspaceView({
  tenantContext,
  userSub,
  refreshUser,
}: CustomersWorkspaceViewProps) {
  const queryClient = useQueryClient();
  const tenantId = tenantContext.tenantId;
  const canManageStatus = canManageCustomerStatus(tenantContext);

  const [page, setPage] = useState(0);
  const [size, setSize] = useState(DEFAULT_CUSTOMER_PAGE_SIZE);
  const [sort, setSort] = useState(DEFAULT_CUSTOMER_SORT);
  const [searchInput, setSearchInput] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [customerType, setCustomerType] = useState<CustomerType | ''>('');
  const [status, setStatus] = useState<CustomerStatus | ''>('');
  const [leadStatusId, setLeadStatusId] = useState('');
  const leadStatuses =
    useQuery({
      ...leadStatusesQueryOptions(userSub, tenantId),
      enabled: Boolean(userSub) && featureFlags.leads,
    }).data ?? [];
  const [showTagsPanel, setShowTagsPanel] = useState(false);
  const [confirmToggleCustomerId, setConfirmToggleCustomerId] = useState<string | null>(null);
  const [statusError, setStatusError] = useState<string | null>(null);

  const customersQuery = useQuery(
    customersListQueryOptions(userSub, tenantId, {
      page,
      size,
      sort,
      search: appliedSearch,
      customerType: customerType || undefined,
      status: status || undefined,
      leadStatusId: leadStatusId || undefined,
    }),
  );

  const statusMutation = useMutation({
    mutationFn: ({ customerId, nextStatus }: { customerId: string; nextStatus: CustomerStatus }) =>
      updateCustomerStatus(tenantId, customerId, { status: nextStatus }),
    onSuccess: (updated) => {
      syncCustomerAfterSave(queryClient, userSub, tenantId, updated);
      setConfirmToggleCustomerId(null);
      setStatusError(null);
    },
    onError: (error) => {
      setConfirmToggleCustomerId(null);
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update customer status.',
      ).then(setStatusError);
    },
  });

  function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAppliedSearch(searchInput.trim());
    setPage(0);
  }

  function handleResetFilters() {
    setSearchInput('');
    setAppliedSearch('');
    setCustomerType('');
    setStatus('');
    setLeadStatusId('');
    setSort(DEFAULT_CUSTOMER_SORT);
    setPage(0);
  }

  const hasActiveFilters =
    appliedSearch.length > 0 || customerType !== '' || status !== '' || leadStatusId !== '';

  const isLoading =
    customersQuery.isPending || (customersQuery.isError && customersQuery.isFetching);
  const pageData = customersQuery.data;

  function renderStatusAction(customer: Customer) {
    if (!canManageStatus) {
      return null;
    }

    const nextStatus: CustomerStatus = customer.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    const actionLabel = customer.status === 'ACTIVE' ? 'Deactivate' : 'Activate';

    if (confirmToggleCustomerId === customer.id) {
      return (
        <span className="inline-flex items-center gap-1">
          <Button
            type="button"
            size="sm"
            variant={customer.status === 'ACTIVE' ? 'destructive' : 'default'}
            disabled={statusMutation.isPending}
            onClick={() => statusMutation.mutate({ customerId: customer.id, nextStatus })}
          >
            Confirm
          </Button>
          <Button
            type="button"
            size="sm"
            variant="ghost"
            disabled={statusMutation.isPending}
            onClick={() => setConfirmToggleCustomerId(null)}
          >
            Cancel
          </Button>
        </span>
      );
    }

    return (
      <Button
        type="button"
        size="sm"
        variant="ghost"
        disabled={statusMutation.isPending}
        onClick={() => setConfirmToggleCustomerId(customer.id)}
      >
        {actionLabel}
      </Button>
    );
  }

  return (
    <div className="space-y-6">
      <section className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">Customers</h1>
            <Badge variant="secondary">{formatBusinessType(tenantContext.businessType)}</Badge>
            <Badge variant="outline">{formatTenantRole(tenantContext.role)}</Badge>
          </div>
          <p className="text-sm text-muted-foreground md:text-base">
            Manage people and organizations for{' '}
            <span className="font-medium text-foreground">{tenantContext.name}</span>.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => setShowTagsPanel((prev) => !prev)}
          >
            <Tag className="h-4 w-4" aria-hidden="true" />
            {showTagsPanel ? 'Hide tags' : 'Manage tags'}
          </Button>
          <Link
            to={`/workspaces/${tenantId}/customers/new`}
            className={buttonVariants({ variant: 'default', size: 'sm' })}
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            New customer
          </Link>
        </div>
      </section>

      {showTagsPanel && (
        <CustomerTagCatalogSection
          tenantId={tenantId}
          userSub={userSub}
          workspace={tenantContext}
          refreshUser={refreshUser}
        />
      )}

      <Card>
        <CardHeader className="space-y-4">
          <div className="flex flex-col gap-1">
            <CardTitle className="text-lg">Customer Directory</CardTitle>
            <CardDescription>
              Search by name, email, or phone, and narrow by customer type or status.
            </CardDescription>
          </div>

          <form
            onSubmit={handleSearchSubmit}
            className="grid grid-cols-1 gap-3 md:grid-cols-12"
            aria-label="Filter customers"
          >
            <div className="relative md:col-span-5 flex gap-2">
              <div className="relative flex-1">
                <Search
                  className="pointer-events-none absolute left-2.5 top-2.5 h-4 w-4 text-muted-foreground"
                  aria-hidden="true"
                />
                <input
                  type="search"
                  aria-label="Search customers"
                  value={searchInput}
                  placeholder="Search name, email, or phone..."
                  onChange={(event) => setSearchInput(event.target.value)}
                  className="flex h-9 w-full rounded-md border border-input bg-background pl-8 pr-3 text-sm"
                />
              </div>
              <Button type="submit" size="sm" variant="secondary">
                Search
              </Button>
            </div>

            <div className="md:col-span-2">
              <select
                aria-label="Filter by customer type"
                value={customerType}
                onChange={(event) => {
                  setCustomerType(event.target.value as CustomerType | '');
                  setPage(0);
                }}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
              >
                <option value="">All types</option>
                <option value="PERSON">Person</option>
                <option value="ORGANIZATION">Organization</option>
              </select>
            </div>

            <div className="md:col-span-2">
              <select
                aria-label="Filter by status"
                value={status}
                onChange={(event) => {
                  setStatus(event.target.value as CustomerStatus | '');
                  setPage(0);
                }}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
              >
                <option value="">All statuses</option>
                <option value="ACTIVE">Active</option>
                <option value="INACTIVE">Inactive</option>
              </select>
            </div>

            {featureFlags.leads && (
              <div className="md:col-span-2">
                <select
                  aria-label="Filter by lead status"
                  value={leadStatusId}
                  onChange={(event) => {
                    setLeadStatusId(event.target.value);
                    setPage(0);
                  }}
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                >
                  <option value="">All lead statuses</option>
                  {leadStatuses.map((option) => (
                    <option key={option.id} value={option.id}>
                      {option.name}
                      {option.retired && ' (removed)'}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div className="md:col-span-3 flex gap-2">
              <select
                aria-label="Sort customers"
                value={sort}
                onChange={(event) => {
                  setSort(event.target.value);
                  setPage(0);
                }}
                className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
              >
                <option value="displayName,asc">Name (A–Z)</option>
                <option value="displayName,desc">Name (Z–A)</option>
                <option value="createdAt,desc">Newest first</option>
                <option value="updatedAt,desc">Recently updated</option>
              </select>
              {hasActiveFilters && (
                <Button type="button" size="sm" variant="ghost" onClick={handleResetFilters}>
                  Reset
                </Button>
              )}
            </div>
          </form>
        </CardHeader>

        <CardContent className="space-y-4">
          {statusError !== null && (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{statusError}</span>
            </div>
          )}

          {isLoading ? (
            <div
              role="status"
              aria-live="polite"
              className="flex items-center justify-center gap-2.5 py-12 text-sm text-muted-foreground"
            >
              <Loader2 className="h-5 w-5 animate-spin" aria-hidden="true" />
              <span>Loading customer directory...</span>
            </div>
          ) : customersQuery.isError || pageData === undefined ? (
            <div
              role="alert"
              className="space-y-3 rounded-lg border border-destructive/30 bg-destructive/5 p-4 text-sm"
            >
              <div className="flex items-start gap-2 text-destructive">
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>
                  {getErrorMessage(
                    customersQuery.error,
                    'Unable to load customers. Please try again.',
                  )}
                </span>
              </div>
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() =>
                  void retryWorkspaceQuery(
                    customersQuery.error,
                    () => customersQuery.refetch({ cancelRefetch: false }),
                    refreshUser,
                  )
                }
              >
                <RefreshCw className="h-4 w-4" aria-hidden="true" />
                Retry
              </Button>
            </div>
          ) : pageData.empty ? (
            <div className="flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed py-12 px-4 text-center">
              <Users className="h-8 w-8 text-muted-foreground" aria-hidden="true" />
              <div className="space-y-1">
                <p className="text-sm font-medium">
                  {hasActiveFilters ? 'No matching customers found' : 'No customers yet'}
                </p>
                <p className="text-xs text-muted-foreground">
                  {hasActiveFilters
                    ? 'Try clearing filters or broadening your search terms.'
                    : 'Add your first person or organization customer to get started.'}
                </p>
              </div>
              {hasActiveFilters ? (
                <Button type="button" size="sm" variant="outline" onClick={handleResetFilters}>
                  Clear filters
                </Button>
              ) : (
                <Link
                  to={`/workspaces/${tenantId}/customers/new`}
                  className={buttonVariants({ variant: 'default', size: 'sm' })}
                >
                  <Plus className="h-4 w-4" aria-hidden="true" />
                  Create customer
                </Link>
              )}
            </div>
          ) : (
            <>
              <div className="overflow-x-auto rounded-lg border">
                <table className="w-full text-left text-sm">
                  <thead className="border-b bg-muted/40 text-xs uppercase text-muted-foreground">
                    <tr>
                      <th className="px-4 py-3 font-medium">Name</th>
                      <th className="px-4 py-3 font-medium">Type</th>
                      <th className="px-4 py-3 font-medium">Email</th>
                      <th className="px-4 py-3 font-medium">Phone</th>
                      <th className="px-4 py-3 font-medium">Added by</th>
                      <th className="px-4 py-3 font-medium">Lead status</th>
                      <th className="px-4 py-3 font-medium">Status</th>
                      <th className="px-4 py-3 text-right font-medium">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y">
                    {pageData.content.map((customer) => (
                      <tr key={customer.id} className="hover:bg-muted/20">
                        <td className="px-4 py-3">
                          <Link
                            to={`/workspaces/${tenantId}/customers/${customer.id}`}
                            className="font-medium text-foreground hover:underline"
                          >
                            {customer.displayName}
                          </Link>
                        </td>
                        <td className="px-4 py-3">
                          <Badge variant="outline">{formatCustomerType(customer.customerType)}</Badge>
                        </td>
                        <td className="px-4 py-3 text-muted-foreground">
                          {customer.email ?? '—'}
                        </td>
                        <td className="px-4 py-3 text-muted-foreground">
                          {customer.phone ?? '—'}
                        </td>
                        <td className="px-4 py-3 text-muted-foreground">
                          {customer.addedBy ?? '—'}
                        </td>
                        <td className="px-4 py-3 text-muted-foreground">
                          {customer.leadStatus ? <StatusBadge status={customer.leadStatus} /> : '—'}
                        </td>
                        <td className="px-4 py-3">
                          <Badge
                            variant={customer.status === 'ACTIVE' ? 'secondary' : 'outline'}
                            className={cn(
                              customer.status === 'INACTIVE' && 'text-muted-foreground',
                            )}
                          >
                            {formatCustomerStatus(customer.status)}
                          </Badge>
                        </td>
                        <td className="px-4 py-3 text-right">
                          <div className="inline-flex items-center justify-end gap-1">
                            <Link
                              to={`/workspaces/${tenantId}/customers/${customer.id}`}
                              className={buttonVariants({ variant: 'ghost', size: 'sm' })}
                            >
                              View
                            </Link>
                            {renderStatusAction(customer)}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <div className="flex flex-col gap-3 pt-2 sm:flex-row sm:items-center sm:justify-between">
                <p className="text-xs text-muted-foreground">
                  Showing {pageData.numberOfElements} of {pageData.totalElements} customers (page{' '}
                  {pageData.page + 1} of {Math.max(pageData.totalPages, 1)})
                </p>

                <div className="flex flex-wrap items-center gap-2">
                  <select
                    aria-label="Rows per page"
                    value={size}
                    onChange={(event) => {
                      setSize(Number(event.target.value));
                      setPage(0);
                    }}
                    className="h-8 rounded-md border border-input bg-background px-2 text-xs"
                  >
                    <option value={10}>10 / page</option>
                    <option value={20}>20 / page</option>
                    <option value={50}>50 / page</option>
                  </select>

                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    disabled={pageData.first}
                    onClick={() => setPage((prev) => Math.max(prev - 1, 0))}
                  >
                    <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                    Previous
                  </Button>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    disabled={pageData.last}
                    onClick={() => setPage((prev) => prev + 1)}
                  >
                    Next
                    <ChevronRight className="h-4 w-4" aria-hidden="true" />
                  </Button>
                </div>
              </div>
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
