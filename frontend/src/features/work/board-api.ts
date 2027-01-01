import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { env } from '@/lib/env';
import { apiFetch } from '@/services/api-client';
import type { ServiceType } from '@/features/sales/sales-api';

export const WORK_STATUSES = [
  'TODO',
  'IN_PROGRESS',
  'REVIEW',
  'RUNNING',
  'DONE',
  'CANCELLED',
] as const;
export type WorkStatus = (typeof WORK_STATUSES)[number];

export const STATUS_LABELS: Record<WorkStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  REVIEW: 'Review',
  RUNNING: 'Running',
  DONE: 'Done',
  CANCELLED: 'Cancelled',
};

export interface WorkCard {
  id: string;
  leadId: string;
  title: string;
  client: string;
  phone: string;
  status: WorkStatus;
  assigneeId: string | null;
  assignee: string | null;
  done: number;
  total: number;
  paid: boolean;
  /** Made from a lead with an agreed price; older work was not. */
  generated: boolean;
}

/** Generated work of this lead that is still waiting for its money. */
export const unpaidWork = (cards: WorkCard[], leadId: string) =>
  cards.find(
    (card) =>
      card.leadId === leadId && card.generated && !card.paid && card.status !== 'CANCELLED',
  );

export interface Board {
  cards: WorkCard[];
  people: { membershipId: string; name: string }[];
}

export interface WorkDetail {
  card: WorkCard;
  businessDetails: string | null;
  language: string;
  /** File names; see workImageUrl. */
  images: string[];
  agreedAmount: number | null;
  canPay: boolean;
  paymentWaiting: boolean;
  canOpenClient: boolean;
  services: {
    id: string;
    title: string;
    details: string | null;
    type: ServiceType;
    done: boolean;
    completedAt: string | null;
    completedBy: string | null;
  }[];
  costs: { line: number; name: string; planned: number; actual: number | null }[] | null;
  history: { text: string; by: string | null; at: string }[];
}

export interface WorkOptions {
  plans: { planId: string; name: string; price: number; serviceIds: string[] }[];
  services: { id: string; name: string; price: number | null; inEveryPlan: boolean }[];
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/work`;
const card = (tenantId: string, id: string) => `${base(tenantId)}/${encodeURIComponent(id)}`;

export const boardKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['workBoard', userSub ?? null, tenantId] as const,
};

export const boardQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  queryOptions({
    queryKey: [...boardKeys.all(userSub, tenantId), 'board'] as const,
    queryFn: () => apiFetch<Board>(base(tenantId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
    // Other people move cards too.
    refetchInterval: 30_000,
  });

export const workDetailQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  id: string,
) =>
  queryOptions({
    queryKey: [...boardKeys.all(userSub, tenantId), 'card', id] as const,
    queryFn: () => apiFetch<WorkDetail>(card(tenantId, id)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

export const workOptionsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  queryOptions({
    queryKey: [...boardKeys.all(userSub, tenantId), 'options'] as const,
    queryFn: () => apiFetch<WorkOptions>(`${base(tenantId)}/options`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

const send = <T = void>(path: string, method: 'POST' | 'PUT', body: unknown) =>
  apiFetch<T>(path, { method, body: JSON.stringify(body) });

export const generateWork = (
  tenantId: string,
  leadId: string,
  body: { planId: string | null; serviceIds: string[]; amount: number | null; details: string },
) => send<{ id: string }>(`${base(tenantId)}/leads/${encodeURIComponent(leadId)}`, 'POST', body);
export const addManualWork = (
  tenantId: string,
  body: Parameters<typeof generateWork>[2] & { phone: string },
) => send<{ id: string }>(`${base(tenantId)}/manual`, 'POST', body);
export const saveWorkDetails = (tenantId: string, id: string, details: string) =>
  send(`${card(tenantId, id)}/details`, 'PUT', { details });
export const addWorkImage = (tenantId: string, id: string, file: File) => {
  const body = new FormData();
  body.append('file', file);
  return apiFetch<void>(`${card(tenantId, id)}/images`, { method: 'POST', body });
};
export const removeWorkImage = (tenantId: string, id: string, name: string) =>
  apiFetch<void>(`${card(tenantId, id)}/images/${encodeURIComponent(name)}`, { method: 'DELETE' });
export const workImageUrl = (tenantId: string, id: string, name: string) =>
  `${env.apiBaseUrl.replace(/\/+$/, '')}${card(tenantId, id)}/images/${encodeURIComponent(name)}`;
export const moveWork = (tenantId: string, id: string, status: WorkStatus) =>
  send(`${card(tenantId, id)}/status`, 'PUT', { status });
export const assignWork = (tenantId: string, id: string, membershipId: string | null) =>
  send(`${card(tenantId, id)}/assignee`, 'PUT', { membershipId });
export const completeService = (tenantId: string, id: string, stepId: string, done: boolean) =>
  send(`${card(tenantId, id)}/services/${encodeURIComponent(stepId)}`, 'PUT', { done });
export const payWork = (tenantId: string, id: string, amount: number, reference: string) =>
  send(`${card(tenantId, id)}/payment`, 'POST', { amount, reference });
