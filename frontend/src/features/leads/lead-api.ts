import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export type LeadStatus =
  | 'NEW'
  | 'INTERESTED'
  | 'FOLLOW_UP'
  | 'CONVERTED'
  | 'NOT_INTERESTED'
  | 'DO_NOT_CONTACT'
  | 'INVALID';

export interface Lead {
  id: string;
  phone: string;
  source: 'OWNER_UPLOAD' | 'AD_WHATSAPP';
  status: LeadStatus;
  assignedMembershipId: string | null;
  assignedTo: string | null;
  customerId: string;
  nextFollowUpDate: string | null;
  createdAt: string;
}

export interface LeadPage {
  content: Lead[];
  page: number;
  totalPages: number;
  totalElements: number;
}

export interface LeadHistory {
  lead: Lead | null;
  history: {
    type: 'ADDED' | 'ASSIGNED' | 'UNASSIGNED';
    employee: string | null;
    by: string | null;
    at: string;
  }[];
}

export interface LeadImportResult {
  added: number;
  duplicate: number;
  invalid: number;
  invalidNumbers: string[];
}

export interface LeadFilters {
  /** '' for everyone, 'pool' for unassigned, otherwise a membership ID. */
  assignee: string;
  search: string;
  page: number;
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/leads`;

export const leadKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['leads', userSub ?? null, tenantId] as const,
};

export function leadListQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  filters: LeadFilters,
) {
  const params = new URLSearchParams({ page: String(filters.page) });
  if (filters.assignee === 'pool') {
    params.set('pool', 'true');
  } else if (filters.assignee) {
    params.set('assignee', filters.assignee);
  }
  if (filters.search) {
    params.set('search', filters.search);
  }
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'list', filters] as const,
    queryFn: () => apiFetch<LeadPage>(`${base(tenantId)}?${params}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function leadAssigneesQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  isOwner: boolean,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'assignees'] as const,
    queryFn: () =>
      apiFetch<{ membershipId: string; name: string }[]>(`${base(tenantId)}/assignees`),
    enabled: Boolean(userSub) && isOwner,
    retry: shouldRetryQuery,
  });
}

export function leadHistoryQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  customerId: string,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'history', customerId] as const,
    queryFn: () =>
      apiFetch<LeadHistory>(`${base(tenantId)}/by-customer/${encodeURIComponent(customerId)}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function importLeads(tenantId: string, numbers: string): Promise<LeadImportResult> {
  return apiFetch<LeadImportResult>(`${base(tenantId)}/import`, {
    method: 'POST',
    body: JSON.stringify({ numbers }),
  });
}

export function assignLeads(
  tenantId: string,
  leadIds: string[],
  membershipId: string | null,
): Promise<void> {
  return apiFetch<void>(`${base(tenantId)}/assign`, {
    method: 'POST',
    body: JSON.stringify({ leadIds, membershipId }),
  });
}

export function formatLeadStatus(status: LeadStatus): string {
  const words = status.toLowerCase().replace(/_/g, ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}
