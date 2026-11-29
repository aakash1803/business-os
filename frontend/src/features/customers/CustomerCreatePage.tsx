import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft } from 'lucide-react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { handleCustomerMutationError } from '@/features/customers/customer-form';
import { syncCustomerAfterSave } from '@/features/customers/customer-query';
import { CustomerForm } from '@/features/customers/CustomerForm';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatBusinessType, formatTenantRole } from '@/features/workspaces/workspace-state';
import { createCustomer } from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';
import type { CreateCustomerRequest } from '@/types/customer';
import type { TenantContext } from '@/types/workspace';

export function CustomerCreatePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading workspace..."
      errorTitle="Unable to open customer form"
    >
      {(tenantContext, { userSub, refreshUser }) => (
        <CustomerCreateView
          tenantContext={tenantContext}
          userSub={userSub}
          refreshUser={refreshUser}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

interface CustomerCreateViewProps {
  tenantContext: TenantContext;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CustomerCreateView({
  tenantContext,
  userSub,
  refreshUser,
}: CustomerCreateViewProps) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const tenantId = tenantContext.tenantId;
  const [submitError, setSubmitError] = useState<string | null>(null);

  const createMutation = useMutation({
    mutationFn: (payload: CreateCustomerRequest) => createCustomer(tenantId, payload),
    onSuccess: (created) => {
      syncCustomerAfterSave(queryClient, userSub, tenantId, created);
      navigate(`/workspaces/${tenantId}/customers/${created.id}`);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to create customer. Please try again.',
      ).then(setSubmitError);
    },
  });

  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <Link
          to={`/workspaces/${tenantId}/customers`}
          className={buttonVariants({ variant: 'ghost', size: 'sm' })}
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to customers
        </Link>
        <div className="flex flex-wrap items-center gap-2.5">
          <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">New Customer</h1>
          <Badge variant="secondary">{formatBusinessType(tenantContext.businessType)}</Badge>
          <Badge variant="outline">{formatTenantRole(tenantContext.role)}</Badge>
        </div>
        <p className="text-sm text-muted-foreground">
          Add a person or organization customer to{' '}
          <span className="font-medium text-foreground">{tenantContext.name}</span>.
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-lg">Basic Information</CardTitle>
          <CardDescription>
            Enter identity and primary contact information for this customer.
          </CardDescription>
        </CardHeader>
        <CardContent>
          <CustomerForm
            mode="create"
            isSubmitting={createMutation.isPending}
            submitError={submitError}
            onSubmit={(payload) => {
              setSubmitError(null);
              createMutation.mutate(payload);
            }}
            onCancel={() => navigate(`/workspaces/${tenantId}/customers`)}
          />
        </CardContent>
      </Card>
    </div>
  );
}
