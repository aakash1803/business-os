import { can } from '@/features/workspaces/workspace-state';
import type { WorkspaceSummary } from '@/types/workspace';
import type {
  AddressType,
  CustomerStatus,
  CustomerType,
} from '@/types/customer';

type Access = Pick<WorkspaceSummary, 'role' | 'permissions'>;

export function canManageCustomerStatus(workspace: Access): boolean {
  return can(workspace, 'RECORDS_MANAGE');
}

export function canDeleteCustomerNote(workspace: Access): boolean {
  return can(workspace, 'RECORDS_MANAGE');
}

export function canManageCustomerTags(workspace: Access): boolean {
  return can(workspace, 'RECORDS_MANAGE');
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
