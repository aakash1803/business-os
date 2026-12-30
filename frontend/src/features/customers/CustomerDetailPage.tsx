import { LeadHistoryCard } from '@/features/leads/LeadHistoryCard';
import { featureFlags } from '@/lib/features';
import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, ArrowLeft, Loader2, Lock, Pencil, RefreshCw } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { handleCustomerMutationError } from '@/features/customers/customer-form';
import {
  customerDetailQueryOptions,
  syncCustomerAfterSave,
} from '@/features/customers/customer-query';
import {
  canManageCustomerStatus,
  formatAuditTimestamp,
  formatCustomerStatus,
  formatCustomerType,
} from '@/features/customers/customer-state';
import { CustomerAddressesSection } from '@/features/customers/CustomerAddressesSection';
import { CustomerForm } from '@/features/customers/CustomerForm';
import { CustomerNotesSection } from '@/features/customers/CustomerNotesSection';
import { CustomerTagsSection } from '@/features/customers/CustomerTagsSection';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import { updateCustomer, updateCustomerStatus } from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';
import type { Customer, CustomerStatus, UpdateCustomerRequest } from '@/types/customer';
import type { TenantContext } from '@/types/workspace';

export function CustomerDetailPage() {
  const { tenantId, customerId } = useParams<{ tenantId: string; customerId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading customer..."
      errorTitle="Unable to load customer"
    >
      {(tenantContext, { userSub, refreshUser }) =>
        customerId ? (
          <CustomerDetailView
            key={`${tenantContext.tenantId}:${customerId}`}
            tenantContext={tenantContext}
            customerId={customerId}
            userSub={userSub}
            refreshUser={refreshUser}
          />
        ) : (
          <Card role="alert" className="max-w-md">
            <CardHeader>
              <CardTitle className="text-lg">Customer not specified</CardTitle>
              <CardDescription>Select a customer from the directory.</CardDescription>
            </CardHeader>
            <CardContent>
              <Link
                to={`/workspaces/${tenantContext.tenantId}/customers`}
                className={buttonVariants({ variant: 'default' })}
              >
                Back to customers
              </Link>
            </CardContent>
          </Card>
        )
      }
    </TenantWorkspaceBoundary>
  );
}

interface CustomerDetailViewProps {
  tenantContext: TenantContext;
  customerId: string;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CustomerDetailView({
  tenantContext,
  customerId,
  userSub,
  refreshUser,
}: CustomerDetailViewProps) {
  const queryClient = useQueryClient();
  const tenantId = tenantContext.tenantId;
  const canManageStatus = canManageCustomerStatus(tenantContext);

  const detailQuery = useQuery(customerDetailQueryOptions(userSub, tenantId, customerId));

  const [isEditingBasicInfo, setIsEditingBasicInfo] = useState(false);
  const [editError, setEditError] = useState<string | null>(null);
  const [confirmStatusChange, setConfirmStatusChange] = useState(false);
  const [statusError, setStatusError] = useState<string | null>(null);

  const updateMutation = useMutation({
    mutationFn: (payload: UpdateCustomerRequest) => updateCustomer(tenantId, customerId, payload),
    onSuccess: (updated) => {
      syncCustomerAfterSave(queryClient, userSub, tenantId, updated);
      setIsEditingBasicInfo(false);
      setEditError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update customer details.',
      ).then(setEditError);
    },
  });

  const statusMutation = useMutation({
    mutationFn: (nextStatus: CustomerStatus) =>
      updateCustomerStatus(tenantId, customerId, { status: nextStatus }),
    onSuccess: (updated) => {
      syncCustomerAfterSave(queryClient, userSub, tenantId, updated);
      setConfirmStatusChange(false);
      setStatusError(null);
    },
    onError: (error) => {
      setConfirmStatusChange(false);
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

  const isLoading = detailQuery.isPending || (detailQuery.isError && detailQuery.isFetching);

  if (isLoading) {
    return (
      <div role="status" className="flex min-h-[40vh] items-center justify-center gap-2.5 text-sm text-muted-foreground">
        <Loader2 className="h-5 w-5 animate-spin" aria-hidden="true" />
        <span>Loading customer details...</span>
      </div>
    );
  }

  if (detailQuery.isError || detailQuery.data === undefined) {
    const status = getErrorStatus(detailQuery.error);
    if (status === 404) {
      return (
        <Card className="max-w-md" role="alert">
          <CardHeader className="space-y-2">
            <CardTitle className="text-lg">Customer not found</CardTitle>
            <CardDescription>
              This customer does not exist in {tenantContext.name} or is no longer accessible.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <Link
              to={`/workspaces/${tenantId}/customers`}
              className={buttonVariants({ variant: 'default' })}
            >
              Back to customers
            </Link>
          </CardContent>
        </Card>
      );
    }

    return (
      <Card className="max-w-md" role="alert">
        <CardHeader className="space-y-2">
          <CardTitle className="text-lg">Unable to load customer</CardTitle>
          <CardDescription>
            {getErrorMessage(detailQuery.error, 'An error occurred while loading this customer.')}
          </CardDescription>
        </CardHeader>
        <CardContent className="flex gap-2">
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
          <Link
            to={`/workspaces/${tenantId}/customers`}
            className={buttonVariants({ variant: 'outline' })}
          >
            Back
          </Link>
        </CardContent>
      </Card>
    );
  }

  const customer: Customer = detailQuery.data;
  const nextStatus: CustomerStatus = customer.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';

  return (
    <div className="space-y-6">
      <section className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-2">
          <Link
            to={`/workspaces/${tenantId}/customers`}
            className={buttonVariants({ variant: 'ghost', size: 'sm' })}
          >
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            Back to customers
          </Link>

          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">
              {customer.displayName}
            </h1>
            <Badge variant="outline">{formatCustomerType(customer.customerType)}</Badge>
            <Badge variant={customer.status === 'ACTIVE' ? 'secondary' : 'outline'}>
              {formatCustomerStatus(customer.status)}
            </Badge>
          </div>
          <p className="text-xs text-muted-foreground">
            {customer.addedBy ? `Added by ${customer.addedBy} · ` : ''}Created{' '}
            {formatAuditTimestamp(customer.createdAt)} · Updated{' '}
            {formatAuditTimestamp(customer.updatedAt)}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {canManageStatus ? (
            confirmStatusChange ? (
              <div className="flex items-center gap-2 rounded-lg border bg-muted/30 px-3 py-1.5">
                <span className="text-xs text-muted-foreground">
                  {nextStatus === 'INACTIVE' ? 'Deactivate customer?' : 'Reactivate customer?'}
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
                {customer.status === 'ACTIVE' ? 'Deactivate customer' : 'Reactivate customer'}
              </Button>
            )
          ) : (
            <div
              role="note"
              className="flex items-center gap-1.5 rounded-md border bg-muted/40 px-3 py-1.5 text-xs text-muted-foreground"
            >
              <Lock className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span>Status changes need the permission to manage records</span>
            </div>
          )}
        </div>
      </section>

      {statusError !== null && (
        <div
          role="alert"
          className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{statusError}</span>
        </div>
      )}

      <Card>
        <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div className="space-y-1">
            <CardTitle className="text-lg">Basic Information</CardTitle>
            <CardDescription>Identity and primary contact fields for this customer.</CardDescription>
          </div>
          {!isEditingBasicInfo && (
            <Button
              type="button"
              size="sm"
              variant="outline"
              onClick={() => {
                setEditError(null);
                setIsEditingBasicInfo(true);
              }}
            >
              <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
              Edit details
            </Button>
          )}
        </CardHeader>
        <CardContent>
          {isEditingBasicInfo ? (
            <CustomerForm
              mode="edit"
              initialCustomer={customer}
              isSubmitting={updateMutation.isPending}
              submitError={editError}
              onSubmit={(payload) => {
                setEditError(null);
                updateMutation.mutate(payload);
              }}
              onCancel={() => {
                setEditError(null);
                setIsEditingBasicInfo(false);
              }}
            />
          ) : (
            <dl className="grid grid-cols-1 gap-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
              <div>
                <dt className="text-xs font-medium text-muted-foreground">Type</dt>
                <dd className="mt-1 font-medium">{formatCustomerType(customer.customerType)}</dd>
              </div>
              {customer.customerType === 'PERSON' && (
                <div>
                  <dt className="text-xs font-medium text-muted-foreground">Full Name</dt>
                  <dd className="mt-1">
                    {[customer.firstName, customer.lastName].filter(Boolean).join(' ') || '—'}
                  </dd>
                </div>
              )}
              <div>
                <dt className="text-xs font-medium text-muted-foreground">Email</dt>
                <dd className="mt-1">{customer.email ?? '—'}</dd>
              </div>
              <div>
                <dt className="text-xs font-medium text-muted-foreground">Phone</dt>
                <dd className="mt-1">{customer.phone ?? '—'}</dd>
              </div>
            </dl>
          )}
        </CardContent>
      </Card>

      {featureFlags.leads && (
        <LeadHistoryCard tenantId={tenantId} customerId={customerId} userSub={userSub} />
      )}

      <CustomerTagsSection
        tenantId={tenantId}
        customerId={customerId}
        userSub={userSub}
        refreshUser={refreshUser}
      />

      <CustomerAddressesSection
        tenantId={tenantId}
        customerId={customerId}
        userSub={userSub}
        refreshUser={refreshUser}
      />

      <CustomerNotesSection
        tenantId={tenantId}
        customerId={customerId}
        userSub={userSub}
        workspace={tenantContext}
        refreshUser={refreshUser}
      />
    </div>
  );
}
