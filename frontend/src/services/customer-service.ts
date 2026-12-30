import { apiFetch } from '@/services/api-client';
import type { PageResponse } from '@/types/common';
import type {
  AssignCustomerTagRequest,
  CreateCustomerAddressRequest,
  CreateCustomerNoteRequest,
  CreateCustomerRequest,
  CreateCustomerTagRequest,
  Customer,
  CustomerAddress,
  CustomerListParams,
  CustomerNote,
  CustomerTag,
  UpdateCustomerAddressRequest,
  UpdateCustomerNoteRequest,
  UpdateCustomerRequest,
  UpdateCustomerStatusRequest,
  UpdateCustomerTagRequest,
} from '@/types/customer';

function tenantCustomersBase(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}/customers`;
}

function tenantCustomerPath(tenantId: string, customerId: string): string {
  return `${tenantCustomersBase(tenantId)}/${encodeURIComponent(customerId)}`;
}

export function listCustomers(
  tenantId: string,
  params: CustomerListParams = {},
): Promise<PageResponse<Customer>> {
  const query = new URLSearchParams();
  if (params.page !== undefined) {
    query.set('page', String(params.page));
  }
  if (params.size !== undefined) {
    query.set('size', String(params.size));
  }
  if (params.sort) {
    query.set('sort', params.sort);
  }
  if (params.search && params.search.trim().length > 0) {
    query.set('search', params.search.trim());
  }
  if (params.customerType) {
    query.set('customerType', params.customerType);
  }
  if (params.leadStatusId) {
    query.set('leadStatusId', params.leadStatusId);
  }
  if (params.status) {
    query.set('status', params.status);
  }

  const queryString = query.toString();
  const path = queryString.length > 0
    ? `${tenantCustomersBase(tenantId)}?${queryString}`
    : tenantCustomersBase(tenantId);

  return apiFetch<PageResponse<Customer>>(path);
}

export function createCustomer(
  tenantId: string,
  input: CreateCustomerRequest,
): Promise<Customer> {
  const payload: Required<CreateCustomerRequest> = {
    customerType: input.customerType,
    displayName: input.displayName,
    firstName: input.firstName ?? null,
    lastName: input.lastName ?? null,
    email: input.email ?? null,
    phone: input.phone ?? null,
  };

  return apiFetch<Customer>(tenantCustomersBase(tenantId), {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function getCustomer(tenantId: string, customerId: string): Promise<Customer> {
  return apiFetch<Customer>(tenantCustomerPath(tenantId, customerId));
}

export function updateCustomer(
  tenantId: string,
  customerId: string,
  input: UpdateCustomerRequest,
): Promise<Customer> {
  const payload: Required<UpdateCustomerRequest> = {
    customerType: input.customerType,
    displayName: input.displayName,
    firstName: input.firstName ?? null,
    lastName: input.lastName ?? null,
    email: input.email ?? null,
    phone: input.phone ?? null,
  };

  return apiFetch<Customer>(tenantCustomerPath(tenantId, customerId), {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}

export function updateCustomerStatus(
  tenantId: string,
  customerId: string,
  input: UpdateCustomerStatusRequest,
): Promise<Customer> {
  return apiFetch<Customer>(`${tenantCustomerPath(tenantId, customerId)}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status: input.status }),
  });
}

export function listCustomerAddresses(
  tenantId: string,
  customerId: string,
): Promise<CustomerAddress[]> {
  return apiFetch<CustomerAddress[]>(`${tenantCustomerPath(tenantId, customerId)}/addresses`);
}

export function createCustomerAddress(
  tenantId: string,
  customerId: string,
  input: CreateCustomerAddressRequest,
): Promise<CustomerAddress> {
  const payload: Required<CreateCustomerAddressRequest> = {
    addressType: input.addressType,
    label: input.label ?? null,
    addressLine1: input.addressLine1,
    addressLine2: input.addressLine2 ?? null,
    city: input.city ?? null,
    state: input.state ?? null,
    postalCode: input.postalCode ?? null,
    countryCode: input.countryCode ?? null,
    isPrimary: Boolean(input.isPrimary),
  };

  return apiFetch<CustomerAddress>(`${tenantCustomerPath(tenantId, customerId)}/addresses`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function updateCustomerAddress(
  tenantId: string,
  customerId: string,
  addressId: string,
  input: UpdateCustomerAddressRequest,
): Promise<CustomerAddress> {
  const payload: Required<UpdateCustomerAddressRequest> = {
    addressType: input.addressType,
    label: input.label ?? null,
    addressLine1: input.addressLine1,
    addressLine2: input.addressLine2 ?? null,
    city: input.city ?? null,
    state: input.state ?? null,
    postalCode: input.postalCode ?? null,
    countryCode: input.countryCode ?? null,
    isPrimary: Boolean(input.isPrimary),
  };

  return apiFetch<CustomerAddress>(
    `${tenantCustomerPath(tenantId, customerId)}/addresses/${encodeURIComponent(addressId)}`,
    {
      method: 'PUT',
      body: JSON.stringify(payload),
    },
  );
}

export function setPrimaryCustomerAddress(
  tenantId: string,
  customerId: string,
  addressId: string,
): Promise<CustomerAddress> {
  return apiFetch<CustomerAddress>(
    `${tenantCustomerPath(tenantId, customerId)}/addresses/${encodeURIComponent(addressId)}/primary`,
    {
      method: 'PATCH',
    },
  );
}

export function listCustomerNotes(tenantId: string, customerId: string): Promise<CustomerNote[]> {
  return apiFetch<CustomerNote[]>(`${tenantCustomerPath(tenantId, customerId)}/notes`);
}

export function createCustomerNote(
  tenantId: string,
  customerId: string,
  input: CreateCustomerNoteRequest,
): Promise<CustomerNote> {
  return apiFetch<CustomerNote>(`${tenantCustomerPath(tenantId, customerId)}/notes`, {
    method: 'POST',
    body: JSON.stringify({ content: input.content }),
  });
}

export function updateCustomerNote(
  tenantId: string,
  customerId: string,
  noteId: string,
  input: UpdateCustomerNoteRequest,
): Promise<CustomerNote> {
  return apiFetch<CustomerNote>(
    `${tenantCustomerPath(tenantId, customerId)}/notes/${encodeURIComponent(noteId)}`,
    {
      method: 'PUT',
      body: JSON.stringify({ content: input.content }),
    },
  );
}

export function deleteCustomerNote(
  tenantId: string,
  customerId: string,
  noteId: string,
): Promise<void> {
  return apiFetch<void>(
    `${tenantCustomerPath(tenantId, customerId)}/notes/${encodeURIComponent(noteId)}`,
    {
      method: 'DELETE',
    },
  );
}

export function listCustomerTags(tenantId: string): Promise<CustomerTag[]> {
  return apiFetch<CustomerTag[]>(`/api/tenants/${encodeURIComponent(tenantId)}/customer-tags`);
}

export function createCustomerTag(
  tenantId: string,
  input: CreateCustomerTagRequest,
): Promise<CustomerTag> {
  return apiFetch<CustomerTag>(`/api/tenants/${encodeURIComponent(tenantId)}/customer-tags`, {
    method: 'POST',
    body: JSON.stringify({
      name: input.name,
      color: input.color ?? null,
    }),
  });
}

export function updateCustomerTag(
  tenantId: string,
  tagId: string,
  input: UpdateCustomerTagRequest,
): Promise<CustomerTag> {
  return apiFetch<CustomerTag>(
    `/api/tenants/${encodeURIComponent(tenantId)}/customer-tags/${encodeURIComponent(tagId)}`,
    {
      method: 'PUT',
      body: JSON.stringify({
        name: input.name,
        color: input.color ?? null,
      }),
    },
  );
}

export function deleteCustomerTag(tenantId: string, tagId: string): Promise<void> {
  return apiFetch<void>(
    `/api/tenants/${encodeURIComponent(tenantId)}/customer-tags/${encodeURIComponent(tagId)}`,
    {
      method: 'DELETE',
    },
  );
}

export function listAssignedCustomerTags(
  tenantId: string,
  customerId: string,
): Promise<CustomerTag[]> {
  return apiFetch<CustomerTag[]>(`${tenantCustomerPath(tenantId, customerId)}/tags`);
}

export function assignCustomerTag(
  tenantId: string,
  customerId: string,
  input: AssignCustomerTagRequest,
): Promise<CustomerTag> {
  return apiFetch<CustomerTag>(`${tenantCustomerPath(tenantId, customerId)}/tags`, {
    method: 'POST',
    body: JSON.stringify({ tagId: input.tagId }),
  });
}

export function removeCustomerTag(
  tenantId: string,
  customerId: string,
  tagId: string,
): Promise<void> {
  return apiFetch<void>(
    `${tenantCustomerPath(tenantId, customerId)}/tags/${encodeURIComponent(tagId)}`,
    {
      method: 'DELETE',
    },
  );
}
