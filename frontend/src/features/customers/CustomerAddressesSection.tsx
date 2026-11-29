import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Loader2, MapPin, Pencil, Plus, RefreshCw, Star } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  handleCustomerMutationError,
  toAddressFormValues,
  validateAddressForm,
  type AddressFormErrors,
  type AddressFormValues,
} from '@/features/customers/customer-form';
import {
  customerAddressesQueryOptions,
  invalidateCustomerAddresses,
} from '@/features/customers/customer-query';
import { formatAddressType } from '@/features/customers/customer-state';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import {
  createCustomerAddress,
  setPrimaryCustomerAddress,
  updateCustomerAddress,
} from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';
import type { AddressType, CustomerAddress } from '@/types/customer';

interface CustomerAddressesSectionProps {
  tenantId: string;
  customerId: string;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

const ADDRESS_TYPE_OPTIONS: readonly AddressType[] = [
  'HOME',
  'WORK',
  'BILLING',
  'SHIPPING',
  'OTHER',
];

function formatAddressLines(address: CustomerAddress): string {
  const locality = [address.city, address.state, address.postalCode]
    .filter((part): part is string => Boolean(part))
    .join(', ');
  return [address.addressLine1, address.addressLine2, locality, address.countryCode]
    .filter((part): part is string => Boolean(part))
    .join(' · ');
}

export function CustomerAddressesSection({
  tenantId,
  customerId,
  userSub,
  refreshUser,
}: CustomerAddressesSectionProps) {
  const queryClient = useQueryClient();
  const addressesQuery = useQuery(customerAddressesQueryOptions(userSub, tenantId, customerId));

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [editingAddress, setEditingAddress] = useState<CustomerAddress | null>(null);
  const [formValues, setFormValues] = useState<AddressFormValues>(() => toAddressFormValues());
  const [formErrors, setFormErrors] = useState<AddressFormErrors>({});
  const [actionError, setActionError] = useState<string | null>(null);

  const createMutation = useMutation({
    mutationFn: (payload: ReturnType<typeof validateAddressForm> & { valid: true }) =>
      createCustomerAddress(tenantId, customerId, payload.payload),
    onSuccess: () => {
      invalidateCustomerAddresses(queryClient, userSub, tenantId, customerId);
      setShowCreateForm(false);
      setFormValues(toAddressFormValues());
      setFormErrors({});
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to add address.',
      ).then(setActionError);
    },
  });

  const updateMutation = useMutation({
    mutationFn: ({
      addressId,
      payload,
    }: {
      addressId: string;
      payload: ReturnType<typeof validateAddressForm> & { valid: true };
    }) => updateCustomerAddress(tenantId, customerId, addressId, payload.payload),
    onSuccess: () => {
      invalidateCustomerAddresses(queryClient, userSub, tenantId, customerId);
      setEditingAddress(null);
      setFormValues(toAddressFormValues());
      setFormErrors({});
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update address.',
      ).then(setActionError);
    },
  });

  const setPrimaryMutation = useMutation({
    mutationFn: (addressId: string) => setPrimaryCustomerAddress(tenantId, customerId, addressId),
    onSuccess: () => {
      invalidateCustomerAddresses(queryClient, userSub, tenantId, customerId);
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to change primary address.',
      ).then(setActionError);
    },
  });

  const isMutating =
    createMutation.isPending || updateMutation.isPending || setPrimaryMutation.isPending;

  function openCreate() {
    setEditingAddress(null);
    setShowCreateForm(true);
    setFormValues(toAddressFormValues());
    setFormErrors({});
    setActionError(null);
  }

  function openEdit(address: CustomerAddress) {
    setShowCreateForm(false);
    setEditingAddress(address);
    setFormValues(toAddressFormValues(address));
    setFormErrors({});
    setActionError(null);
  }

  function cancelForm() {
    setShowCreateForm(false);
    setEditingAddress(null);
    setFormErrors({});
    setActionError(null);
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isMutating) {
      return;
    }

    const validation = validateAddressForm(formValues);
    if (!validation.valid) {
      setFormErrors(validation.errors);
      return;
    }

    setFormErrors({});
    setActionError(null);
    if (editingAddress) {
      updateMutation.mutate({ addressId: editingAddress.id, payload: validation });
    } else {
      createMutation.mutate(validation);
    }
  }

  const isLoading = addressesQuery.isPending || (addressesQuery.isError && addressesQuery.isFetching);

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <MapPin className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <CardTitle className="text-lg">Addresses</CardTitle>
          </div>
          <CardDescription>Billing, shipping, and contact addresses for this customer.</CardDescription>
        </div>

        {!showCreateForm && editingAddress === null && (
          <Button type="button" size="sm" variant="outline" onClick={openCreate}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            Add address
          </Button>
        )}
      </CardHeader>

      <CardContent className="space-y-4">
        {actionError !== null && (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            <span>{actionError}</span>
          </div>
        )}

        {(showCreateForm || editingAddress !== null) && (
          <form
            onSubmit={handleSubmit}
            noValidate
            className="space-y-4 rounded-lg border bg-muted/20 p-4"
          >
            <p className="text-sm font-medium">
              {editingAddress ? 'Edit address' : 'Add new address'}
            </p>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <label htmlFor="addr-type" className="text-xs font-medium">
                  Address Type <span className="text-destructive">*</span>
                </label>
                <select
                  id="addr-type"
                  value={formValues.addressType}
                  disabled={isMutating}
                  onChange={(event) =>
                    setFormValues((prev) => ({
                      ...prev,
                      addressType: event.target.value as AddressType,
                    }))
                  }
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                >
                  {ADDRESS_TYPE_OPTIONS.map((type) => (
                    <option key={type} value={type}>
                      {formatAddressType(type)}
                    </option>
                  ))}
                </select>
              </div>
              <div className="space-y-1.5">
                <label htmlFor="addr-label" className="text-xs font-medium">
                  Label (optional)
                </label>
                <input
                  id="addr-label"
                  type="text"
                  value={formValues.label}
                  disabled={isMutating}
                  placeholder="e.g., Head Office"
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, label: event.target.value }))
                  }
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                />
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <label htmlFor="addr-line1" className="text-xs font-medium">
                  Address Line 1 <span className="text-destructive">*</span>
                </label>
                <input
                  id="addr-line1"
                  type="text"
                  value={formValues.addressLine1}
                  disabled={isMutating}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, addressLine1: event.target.value }))
                  }
                  className={cn(
                    'flex h-9 w-full rounded-md border bg-background px-3 text-sm',
                    formErrors.addressLine1 ? 'border-destructive' : 'border-input',
                  )}
                />
                {formErrors.addressLine1 && (
                  <p className="text-xs text-destructive">{formErrors.addressLine1}</p>
                )}
              </div>
              <div className="space-y-1.5">
                <label htmlFor="addr-line2" className="text-xs font-medium">
                  Address Line 2
                </label>
                <input
                  id="addr-line2"
                  type="text"
                  value={formValues.addressLine2}
                  disabled={isMutating}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, addressLine2: event.target.value }))
                  }
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                />
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
              <div className="space-y-1.5">
                <label htmlFor="addr-city" className="text-xs font-medium">
                  City
                </label>
                <input
                  id="addr-city"
                  type="text"
                  value={formValues.city}
                  disabled={isMutating}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, city: event.target.value }))
                  }
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="addr-state" className="text-xs font-medium">
                  State
                </label>
                <input
                  id="addr-state"
                  type="text"
                  value={formValues.state}
                  disabled={isMutating}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, state: event.target.value }))
                  }
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="addr-postal" className="text-xs font-medium">
                  Postal Code
                </label>
                <input
                  id="addr-postal"
                  type="text"
                  value={formValues.postalCode}
                  disabled={isMutating}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, postalCode: event.target.value }))
                  }
                  className="flex h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="addr-country" className="text-xs font-medium">
                  Country Code
                </label>
                <input
                  id="addr-country"
                  type="text"
                  maxLength={2}
                  value={formValues.countryCode}
                  disabled={isMutating}
                  placeholder="IN"
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, countryCode: event.target.value }))
                  }
                  className={cn(
                    'flex h-9 w-full rounded-md border bg-background px-3 text-sm uppercase',
                    formErrors.countryCode ? 'border-destructive' : 'border-input',
                  )}
                />
                {formErrors.countryCode && (
                  <p className="text-xs text-destructive">{formErrors.countryCode}</p>
                )}
              </div>
            </div>

            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={formValues.isPrimary}
                disabled={isMutating}
                onChange={(event) =>
                  setFormValues((prev) => ({ ...prev, isPrimary: event.target.checked }))
                }
                className="h-4 w-4 rounded border-input"
              />
              <span>Set as primary address</span>
            </label>

            <div className="flex items-center justify-end gap-2">
              <Button type="button" size="sm" variant="outline" onClick={cancelForm} disabled={isMutating}>
                Cancel
              </Button>
              <Button type="submit" size="sm" disabled={isMutating}>
                {isMutating && <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />}
                {editingAddress ? 'Save address' : 'Add address'}
              </Button>
            </div>
          </form>
        )}

        {isLoading ? (
          <div role="status" className="flex items-center gap-2 py-3 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading addresses...</span>
          </div>
        ) : addressesQuery.isError || addressesQuery.data === undefined ? (
          <div role="alert" className="space-y-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
            <p className="text-destructive">
              {getErrorMessage(addressesQuery.error, 'Unable to load addresses.')}
            </p>
            <Button
              type="button"
              size="sm"
              variant="outline"
              onClick={() =>
                void retryWorkspaceQuery(
                  addressesQuery.error,
                  () => addressesQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
              Retry addresses
            </Button>
          </div>
        ) : addressesQuery.data.length === 0 ? (
          <p className="text-sm text-muted-foreground">No addresses saved for this customer yet.</p>
        ) : (
          <ul className="space-y-3">
            {addressesQuery.data.map((address) => (
              <li
                key={address.id}
                className="flex flex-col gap-3 rounded-lg border p-3.5 sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge variant="secondary">{formatAddressType(address.addressType)}</Badge>
                    {address.label && (
                      <span className="text-sm font-medium text-foreground">{address.label}</span>
                    )}
                    {address.isPrimary && (
                      <Badge variant="default" className="gap-1">
                        <Star className="h-3 w-3" aria-hidden="true" />
                        Primary
                      </Badge>
                    )}
                  </div>
                  <p className="text-sm text-muted-foreground">{formatAddressLines(address)}</p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  {!address.isPrimary && (
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      disabled={isMutating}
                      onClick={() => setPrimaryMutation.mutate(address.id)}
                    >
                      Set primary
                    </Button>
                  )}
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    disabled={isMutating}
                    onClick={() => openEdit(address)}
                  >
                    <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                    Edit
                  </Button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
