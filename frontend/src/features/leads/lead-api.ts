import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export type StatusCategory = 'OPEN' | 'WON' | 'LOST' | 'INVALID' | 'DO_NOT_CONTACT';

/** One of the business's own lead statuses. */
export interface LeadStatus {
  id: string;
  name: string;
  category: StatusCategory;
  /** Set on the statuses the app applies by itself. */
  builtIn: 'NEW' | 'CONVERTED' | 'DO_NOT_CONTACT' | 'INVALID' | null;
  takesPayment: boolean;
  retired: boolean;
}

export type CallOutcome = 'CONNECTED' | 'NO_ANSWER' | 'BUSY' | 'SWITCHED_OFF' | 'WRONG_NUMBER';

export interface TodayList {
  date: string;
  total: number;
  done: number;
  items: {
    kind: 'FOLLOW_UP' | 'CARRIED' | 'NEW' | 'AD';
    state: 'PENDING' | 'DONE';
    lead: Lead;
    lastOutcome?: CallOutcome | null;
    lastNote?: string | null;
  }[];
}

export interface CallRecord {
  outcome: CallOutcome;
  statusId: string | null;
  followUpDate: string | null;
  note: string | null;
}

export interface LeadLimits {
  defaultLimit: number;
  employees: { membershipId: string; name: string; limit: number | null }[];
}

export interface Lead {
  id: string;
  phone: string;
  source: 'OWNER_UPLOAD' | 'AD_WHATSAPP';
  status: LeadStatus;
  assignedMembershipId: string | null;
  assignedTo: string | null;
  customerId: string;
  nextFollowUpDate: string | null;
  unansweredAttempts: number;
  needsReview: boolean;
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
    type: 'ADDED' | 'ASSIGNED' | 'UNASSIGNED' | 'CALL' | 'PAYMENT' | 'NEEDS_REVIEW' | 'NOTE' | 'ACTION';
    amount?: number | null;
    employee: string | null;
    by: string | null;
    at: string;
    outcome?: CallOutcome | null;
    status?: LeadStatus | null;
    followUpDate?: string | null;
    note?: string | null;
  }[];
}

export interface LeadImportResult {
  added: number;
  duplicate: number;
  invalid: number;
  invalidNumbers: string[];
}

export interface LeadFilters {
  /** '' for everyone, 'pool' for unassigned, 'review', otherwise a membership ID. */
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
  if (filters.assignee === 'review') {
    params.set('review', 'true');
  } else if (filters.assignee === 'pool') {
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

export function todayQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'today'] as const,
    queryFn: () => apiFetch<TodayList>(`${base(tenantId)}/today`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function leadQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  leadId: string,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'detail', leadId] as const,
    queryFn: () => apiFetch<Lead>(`${base(tenantId)}/${encodeURIComponent(leadId)}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function leadLimitsQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'limits'] as const,
    queryFn: () => apiFetch<LeadLimits>(`${base(tenantId)}/limits`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function updateLeadLimits(tenantId: string, limits: LeadLimits): Promise<LeadLimits> {
  return apiFetch<LeadLimits>(`${base(tenantId)}/limits`, {
    method: 'PUT',
    body: JSON.stringify(limits),
  });
}

export interface GenerateResult {
  employees: { name: string; total: number }[];
  unassigned: number;
}

export function generateLists(tenantId: string): Promise<GenerateResult> {
  return apiFetch<GenerateResult>(`${base(tenantId)}/generate`, { method: 'POST' });
}

export function recordPayment(
  tenantId: string,
  leadId: string,
  body: { amount: number | null; planId: string | null; note: string | null; reference: string },
): Promise<Lead> {
  return apiFetch<Lead>(`${base(tenantId)}/${encodeURIComponent(leadId)}/payments`, {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export function recordCall(tenantId: string, leadId: string, call: CallRecord): Promise<Lead> {
  return apiFetch<Lead>(`${base(tenantId)}/${encodeURIComponent(leadId)}/calls`, {
    method: 'POST',
    body: JSON.stringify(call),
  });
}

export function addAdLead(tenantId: string, phone: string): Promise<Lead> {
  return apiFetch<Lead>(`${base(tenantId)}/ad`, {
    method: 'POST',
    body: JSON.stringify({ phone }),
  });
}

export function formatOutcome(outcome: CallOutcome): string {
  const words = outcome.toLowerCase().replace(/_/g, ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** The next lead still to call after this one, going round to the top of the list. */
export function nextPendingLead(list: TodayList, currentId: string): string | null {
  const at = list.items.findIndex((item) => item.lead.id === currentId);
  const fromHere = [...list.items.slice(at + 1), ...list.items.slice(0, at + 1)];
  return (
    fromHere.find((item) => item.state === 'PENDING' && item.lead.id !== currentId)?.lead.id ?? null
  );
}

export function addLeadNote(tenantId: string, leadId: string, text: string): Promise<void> {
  return apiFetch<void>(`${base(tenantId)}/${encodeURIComponent(leadId)}/notes`, {
    method: 'POST',
    body: JSON.stringify({ text }),
  });
}

export function logLeadAction(tenantId: string, leadId: string, name: string): Promise<void> {
  return apiFetch<void>(`${base(tenantId)}/${encodeURIComponent(leadId)}/actions`, {
    method: 'POST',
    body: JSON.stringify({ text: name }),
  });
}
