import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';
import type { LeadStatus, StatusCategory } from '@/features/leads/lead-api';

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/lead-statuses`;
const one = (tenantId: string, id: string) => `${base(tenantId)}/${encodeURIComponent(id)}`;

export function leadStatusesQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: ['lead-statuses', userSub ?? null, tenantId] as const,
    queryFn: () => apiFetch<LeadStatus[]>(base(tenantId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function addLeadStatus(
  tenantId: string,
  status: { name: string; category: StatusCategory; takesPayment: boolean },
): Promise<void> {
  return apiFetch<void>(base(tenantId), { method: 'POST', body: JSON.stringify(status) });
}

export function changeLeadStatus(
  tenantId: string,
  id: string,
  change: { name: string; takesPayment: boolean },
): Promise<void> {
  return apiFetch<void>(one(tenantId, id), { method: 'PUT', body: JSON.stringify(change) });
}

export function reorderLeadStatuses(tenantId: string, statusIds: string[]): Promise<void> {
  return apiFetch<void>(`${base(tenantId)}/order`, {
    method: 'PUT',
    body: JSON.stringify({ statusIds }),
  });
}

export function removeLeadStatus(tenantId: string, id: string): Promise<void> {
  return apiFetch<void>(one(tenantId, id), { method: 'DELETE' });
}
