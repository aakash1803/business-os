import { queryOptions, type QueryClient } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import {
  listAssignedCustomerTags,
  listCustomerAddresses,
  listCustomerNotes,
  listCustomers,
  listCustomerTags,
  getCustomer,
} from '@/services/customer-service';
import type { Customer, CustomerListParams } from '@/types/customer';

export const DEFAULT_CUSTOMER_PAGE_SIZE = 20;
export const DEFAULT_CUSTOMER_SORT = 'displayName,asc';

export function normalizeCustomerListParams(params: CustomerListParams = {}) {
  return {
    page: params.page ?? 0,
    size: params.size ?? DEFAULT_CUSTOMER_PAGE_SIZE,
    sort: params.sort ?? DEFAULT_CUSTOMER_SORT,
    search: params.search?.trim() ?? '',
    customerType: params.customerType ?? null,
    status: params.status ?? null,
  } as const;
}

export const customerKeys = {
  tenantScope: (userSub?: string | null, tenantId?: string | null) =>
    ['customers', userSub ?? null, tenantId ?? null] as const,
  lists: (userSub?: string | null, tenantId?: string | null) =>
    ['customers', userSub ?? null, tenantId ?? null, 'list'] as const,
  list: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    params: CustomerListParams = {},
  ) =>
    [
      'customers',
      userSub ?? null,
      tenantId ?? null,
      'list',
      normalizeCustomerListParams(params),
      // Only when filtering, so unfiltered keys stay as they were.
      ...(params.leadStatusId ? [params.leadStatusId] : []),
    ] as const,
  details: (userSub?: string | null, tenantId?: string | null) =>
    ['customers', userSub ?? null, tenantId ?? null, 'detail'] as const,
  detail: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    customerId: string | null | undefined,
  ) =>
    ['customers', userSub ?? null, tenantId ?? null, 'detail', customerId ?? null] as const,
  addresses: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    customerId: string | null | undefined,
  ) =>
    [
      'customers',
      userSub ?? null,
      tenantId ?? null,
      'detail',
      customerId ?? null,
      'addresses',
    ] as const,
  notes: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    customerId: string | null | undefined,
  ) =>
    [
      'customers',
      userSub ?? null,
      tenantId ?? null,
      'detail',
      customerId ?? null,
      'notes',
    ] as const,
  assignedTags: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    customerId: string | null | undefined,
  ) =>
    [
      'customers',
      userSub ?? null,
      tenantId ?? null,
      'detail',
      customerId ?? null,
      'tags',
    ] as const,
  tenantTags: (userSub?: string | null, tenantId?: string | null) =>
    ['customers', userSub ?? null, tenantId ?? null, 'tenant-tags'] as const,
};

export function customersListQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  params: CustomerListParams = {},
) {
  const normalized = normalizeCustomerListParams(params);
  return queryOptions({
    queryKey: customerKeys.list(userSub, tenantId, params),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listCustomers(tenantId, {
        page: normalized.page,
        size: normalized.size,
        sort: normalized.sort,
        search: normalized.search || undefined,
        customerType: normalized.customerType ?? undefined,
        status: normalized.status ?? undefined,
        leadStatusId: params.leadStatusId,
      });
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function customerDetailQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  customerId: string | null | undefined,
) {
  return queryOptions({
    queryKey: customerKeys.detail(userSub, tenantId, customerId),
    queryFn: () => {
      if (!tenantId || !customerId) {
        return Promise.reject(new Error('Tenant ID and customer ID are required'));
      }
      return getCustomer(tenantId, customerId);
    },
    enabled: Boolean(userSub && tenantId && customerId),
    retry: shouldRetryQuery,
  });
}

export function customerAddressesQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  customerId: string | null | undefined,
) {
  return queryOptions({
    queryKey: customerKeys.addresses(userSub, tenantId, customerId),
    queryFn: () => {
      if (!tenantId || !customerId) {
        return Promise.reject(new Error('Tenant ID and customer ID are required'));
      }
      return listCustomerAddresses(tenantId, customerId);
    },
    enabled: Boolean(userSub && tenantId && customerId),
    retry: shouldRetryQuery,
  });
}

export function customerNotesQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  customerId: string | null | undefined,
) {
  return queryOptions({
    queryKey: customerKeys.notes(userSub, tenantId, customerId),
    queryFn: () => {
      if (!tenantId || !customerId) {
        return Promise.reject(new Error('Tenant ID and customer ID are required'));
      }
      return listCustomerNotes(tenantId, customerId);
    },
    enabled: Boolean(userSub && tenantId && customerId),
    retry: shouldRetryQuery,
  });
}

export function customerAssignedTagsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  customerId: string | null | undefined,
) {
  return queryOptions({
    queryKey: customerKeys.assignedTags(userSub, tenantId, customerId),
    queryFn: () => {
      if (!tenantId || !customerId) {
        return Promise.reject(new Error('Tenant ID and customer ID are required'));
      }
      return listAssignedCustomerTags(tenantId, customerId);
    },
    enabled: Boolean(userSub && tenantId && customerId),
    retry: shouldRetryQuery,
  });
}

export function tenantTagsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
) {
  return queryOptions({
    queryKey: customerKeys.tenantTags(userSub, tenantId),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listCustomerTags(tenantId);
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function syncCustomerAfterSave(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  customer: Customer,
): void {
  queryClient.setQueryData(
    customerKeys.detail(userSub, tenantId, customer.id),
    customer,
  );
  void queryClient.invalidateQueries({
    queryKey: customerKeys.lists(userSub, tenantId),
  });
}

export function invalidateCustomerAddresses(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  customerId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: customerKeys.addresses(userSub, tenantId, customerId),
  });
}

export function invalidateCustomerNotes(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  customerId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: customerKeys.notes(userSub, tenantId, customerId),
  });
}

export function invalidateCustomerAssignedTags(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  customerId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: customerKeys.assignedTags(userSub, tenantId, customerId),
  });
}

export function invalidateTenantTags(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: customerKeys.tenantTags(userSub, tenantId),
  });
  void queryClient.invalidateQueries({
    queryKey: customerKeys.details(userSub, tenantId),
  });
}
