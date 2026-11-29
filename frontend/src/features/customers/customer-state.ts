import type { TenantRole } from '@/types/workspace';
import type {
  AddressType,
  CustomerStatus,
  CustomerType,
} from '@/types/customer';

const MANAGER_OR_ABOVE_ROLES = new Set<TenantRole>(['OWNER', 'ADMIN', 'MANAGER']);

export function canManageCustomerStatus(role: TenantRole): boolean {
  return MANAGER_OR_ABOVE_ROLES.has(role);
}

export function canDeleteCustomerNote(role: TenantRole): boolean {
  return MANAGER_OR_ABOVE_ROLES.has(role);
}

export function canManageCustomerTags(role: TenantRole): boolean {
  return MANAGER_OR_ABOVE_ROLES.has(role);
}

const CUSTOMER_TYPE_LABELS: Record<CustomerType, string> = {
  PERSON: 'Person',
  ORGANIZATION: 'Organization',
};

const CUSTOMER_STATUS_LABELS: Record<CustomerStatus, string> = {
  ACTIVE: 'Active',
  INACTIVE: 'Inactive',
};

const ADDRESS_TYPE_LABELS: Record<AddressType, string> = {
  HOME: 'Home',
  WORK: 'Work',
  BILLING: 'Billing',
  SHIPPING: 'Shipping',
  OTHER: 'Other',
};

export function formatCustomerType(type: CustomerType): string {
  return CUSTOMER_TYPE_LABELS[type];
}

export function formatCustomerStatus(status: CustomerStatus): string {
  return CUSTOMER_STATUS_LABELS[status];
}

export function formatAddressType(type: AddressType): string {
  return ADDRESS_TYPE_LABELS[type];
}

export function formatAuditTimestamp(isoString: string): string {
  try {
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) {
      return isoString;
    }
    return date.toLocaleString();
  } catch {
    return isoString;
  }
}
