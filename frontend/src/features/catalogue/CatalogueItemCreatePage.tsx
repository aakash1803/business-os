import { featureFlags } from '@/lib/features';
import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Loader2, Lock, SlidersHorizontal } from 'lucide-react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  canManageCapabilities,
  canManageCatalogue,
  handleCatalogueMutationError,
  toCatalogueItemFormValues,
} from '@/features/catalogue/catalogue-form';
import {
  catalogueCategoriesQueryOptions,
  invalidateTenantCapabilities,
  syncCatalogueItemAfterSave,
  tenantCapabilitiesQueryOptions,
} from '@/features/catalogue/catalogue-query';
import { CatalogueItemForm } from '@/features/catalogue/CatalogueItemForm';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatBusinessType, formatTenantRole } from '@/features/workspaces/workspace-state';
import { getErrorStatus } from '@/lib/errors';
import { createCatalogueItem } from '@/services/catalogue-service';
import type { AuthUser } from '@/types/auth';
import type { SaveCatalogueItemRequest } from '@/types/catalogue';
import type { TenantContext } from '@/types/workspace';

export function CatalogueItemCreatePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading workspace..."
      errorTitle="Unable to open offering form"
    >
      {(tenantContext, { userSub, refreshUser }) => (
        <CatalogueItemCreateView
          tenantContext={tenantContext}
          userSub={userSub}
          refreshUser={refreshUser}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

interface CatalogueItemCreateViewProps {
  tenantContext: TenantContext;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

function CatalogueItemCreateView({
  tenantContext,
  userSub,
  refreshUser,
}: CatalogueItemCreateViewProps) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const tenantId = tenantContext.tenantId;
  const canManage = canManageCatalogue(tenantContext.role);
  const canConfigureCapabilities =
    featureFlags.capabilities && canManageCapabilities(tenantContext.role);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const capabilitiesQuery = useQuery(tenantCapabilitiesQueryOptions(userSub, tenantId));
  const catalogueEnabled = Boolean(
    capabilitiesQuery.data?.find((item) => item.capability === 'CATALOGUE')?.enabled,
  );
  const categoriesQuery = useQuery(
    catalogueCategoriesQueryOptions(userSub, tenantId, undefined, catalogueEnabled && canManage),
  );

  const createMutation = useMutation({
    mutationFn: (payload: SaveCatalogueItemRequest) => createCatalogueItem(tenantId, payload),
    onSuccess: (created) => {
      syncCatalogueItemAfterSave(queryClient, userSub, tenantId, created);
      navigate(`/workspaces/${tenantId}/catalogue/${created.id}`);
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
        'Unable to create catalogue offering. Please try again.',
      ).then(setSubmitError);
    },
  });

  if (capabilitiesQuery.isPending) {
    return (
      <Card>
        <CardContent className="flex items-center gap-2 py-8 text-sm text-slate-600">
          <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
          Loading workspace capabilities...
        </CardContent>
      </Card>
    );
  }

  if (!catalogueEnabled) {
    return (
      <Card className="max-w-xl">
        <CardHeader className="space-y-2">
          <CardTitle className="flex items-center gap-2 text-lg">
            <SlidersHorizontal className="h-5 w-5 text-slate-500" aria-hidden="true" />
            Catalogue capability is disabled
          </CardTitle>
          <CardDescription>
            Enable the Catalogue capability before creating new products or services.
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

  if (!canManage) {
    return (
      <Card className="max-w-xl" role="alert">
        <CardHeader className="space-y-2">
          <CardTitle className="flex items-center gap-2 text-lg">
            <Lock className="h-5 w-5 text-slate-500" aria-hidden="true" />
            Read-only access
          </CardTitle>
          <CardDescription>
            Only workspace owners, admins, and managers can create products and services.
          </CardDescription>
        </CardHeader>
        <CardContent>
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

  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <Link
          to={`/workspaces/${tenantId}/catalogue`}
          className={buttonVariants({ variant: 'ghost', size: 'sm' })}
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to catalogue
        </Link>
        <div className="flex flex-wrap items-center gap-2.5">
          <h1 className="text-2xl font-semibold tracking-tight text-slate-900">
            New Catalogue Offering
          </h1>
          <Badge variant="secondary">{formatBusinessType(tenantContext.businessType)}</Badge>
          <Badge variant="outline">{formatTenantRole(tenantContext.role)}</Badge>
        </div>
        <p className="text-sm text-slate-600">
          Add a product or service to{' '}
          <span className="font-medium text-slate-900">{tenantContext.name}</span>.
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-lg">Offering Details</CardTitle>
          <CardDescription>
            Configure pricing, category, and product or service details.
          </CardDescription>
        </CardHeader>
        <CardContent>
          <CatalogueItemForm
            initialValues={toCatalogueItemFormValues()}
            categories={categoriesQuery.data ?? []}
            isEditing={false}
            isSubmitting={createMutation.isPending}
            serverError={submitError}
            submitLabel="Create offering"
            cancelTo={`/workspaces/${tenantId}/catalogue`}
            onSubmit={(payload) => {
              setSubmitError(null);
              createMutation.mutate(payload);
            }}
          />
        </CardContent>
      </Card>
    </div>
  );
}
