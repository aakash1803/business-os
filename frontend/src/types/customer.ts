import type { LeadStatus } from '@/features/leads/lead-api';
export type CustomerType = 'PERSON' | 'ORGANIZATION';

export type CustomerStatus = 'ACTIVE' | 'INACTIVE';

export type AddressType = 'BILLING' | 'SHIPPING' | 'HOME' | 'WORK' | 'OTHER';

export interface Customer {
  id: string;
  tenantId: string;
  customerType: CustomerType;
  displayName: string;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  status: CustomerStatus;
  createdAt: string;
  createdBy: string;
  addedBy?: string | null;
  leadStatus?: LeadStatus | null;
  updatedAt: string;
  updatedBy: string;
}

export interface CreateCustomerRequest {
  customerType: CustomerType;
  displayName: string;
  firstName?: string | null;
  lastName?: string | null;
  email?: string | null;
  phone?: string | null;
}

export interface UpdateCustomerRequest {
  customerType: CustomerType;
  displayName: string;
  firstName?: string | null;
  lastName?: string | null;
  email?: string | null;
  phone?: string | null;
}

export interface UpdateCustomerStatusRequest {
  status: CustomerStatus;
}

export interface CustomerListParams {
  page?: number;
  size?: number;
  sort?: string;
  search?: string;
  customerType?: CustomerType;
  status?: CustomerStatus;
  leadStatus?: LeadStatus;
}

export interface CustomerAddress {
  id: string;
  tenantId: string;
  customerId: string;
  addressType: AddressType;
  label: string | null;
  addressLine1: string;
  addressLine2: string | null;
  city: string | null;
  state: string | null;
  postalCode: string | null;
  countryCode: string | null;
  isPrimary: boolean;
  createdAt: string;
  createdBy: string;
  updatedAt: string;
  updatedBy: string;
}

export interface CreateCustomerAddressRequest {
  addressType: AddressType;
  label?: string | null;
  addressLine1: string;
  addressLine2?: string | null;
  city?: string | null;
  state?: string | null;
  postalCode?: string | null;
  countryCode?: string | null;
  isPrimary?: boolean;
}

export interface UpdateCustomerAddressRequest {
  addressType: AddressType;
  label?: string | null;
  addressLine1: string;
  addressLine2?: string | null;
  city?: string | null;
  state?: string | null;
  postalCode?: string | null;
  countryCode?: string | null;
  isPrimary?: boolean;
}

export interface CustomerNote {
  id: string;
  tenantId: string;
  customerId: string;
  content: string;
  createdAt: string;
  createdBy: string;
  updatedAt: string;
  updatedBy: string;
}

export interface CreateCustomerNoteRequest {
  content: string;
}

export interface UpdateCustomerNoteRequest {
  content: string;
}

export interface CustomerTag {
  id: string;
  tenantId: string;
  name: string;
  color: string | null;
  createdAt: string;
  createdBy: string;
  updatedAt: string;
  updatedBy: string;
}

export interface CreateCustomerTagRequest {
  name: string;
  color?: string | null;
}

export interface UpdateCustomerTagRequest {
  name: string;
  color?: string | null;
}

export interface AssignCustomerTagRequest {
  tagId: string;
}
