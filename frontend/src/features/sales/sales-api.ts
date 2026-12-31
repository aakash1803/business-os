import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface CostLine {
  name: string;
  kind: 'AMOUNT' | 'PERCENT';
  value: number;
  visible: boolean;
  incentive: boolean;
  adBudget: boolean;
}

/** In the order the work is done. */
export const SERVICE_TYPES = [
  'TEXT',
  'IMAGE',
  'VIDEO',
  'WEBSITE',
  'AD_CAMPAIGN',
  'GENERAL',
] as const;

export type ServiceType = (typeof SERVICE_TYPES)[number];

export interface Service {
  id: string;
  name: string;
  type: ServiceType;
  prompt: string | null;
  instructions: string | null;
  beforePayment: boolean;
  /** What it costs on its own; null when it is only sold inside a plan. */
  price: number | null;
}

export interface SalePlan {
  id: string;
  name: string | null;
  price: number;
  serviceIds: string[];
  costLines: CostLine[];
}

export interface Setup {
  gstPercent: number;
  services: Service[];
  plans: SalePlan[];
}

export interface OnSale {
  planId: string;
  name: string;
  price: number;
  incentive: number;
  costs: { name: string; amount: number }[];
}

export interface Payment {
  id: string;
  leadId: string;
  phone: string;
  amount: number;
  planName: string | null;
  serviceName: string | null;
  seller: string | null;
  incentive: number;
  paidOn: string;
  at: string;
  status: 'REPORTED' | 'CONFIRMED' | 'REJECTED';
  rejectReason: string | null;
  planPrice: number | null;
  reference: string | null;
  recordedBy: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
}

export interface Job {
  id: string;
  title: string;
  phone: string;
  leadId: string;
  done: boolean;
  steps: {
    id: string;
    title: string;
    details: string | null;
    state: 'SELLER' | 'LOCKED' | 'WAITING' | 'ASSIGNED' | 'DONE';
    type: ServiceType;
    assignee: string | null;
    date: string | null;
  }[];
  /** Null unless the owner is looking. */
  costs: { line: number; name: string; planned: number; actual: number | null }[] | null;
}

export const recordSpend = (tenantId: string, jobId: string, actual: Record<number, number>) =>
  send(`${base(tenantId)}/jobs/${encodeURIComponent(jobId)}/spend`, 'PUT', { actual });

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/sales`;
const send = (path: string, method: string, body?: unknown) =>
  apiFetch<void>(path, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });

export const salesKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['sales', userSub ?? null, tenantId] as const,
};

function query<T>(userSub: string | null | undefined, tenantId: string, part: string) {
  return queryOptions({
    queryKey: [...salesKeys.all(userSub, tenantId), part] as const,
    queryFn: () => apiFetch<T>(`${base(tenantId)}/${part}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export const setupQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<Setup>(userSub, tenantId, 'setup');
export const onSaleQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<OnSale[]>(userSub, tenantId, 'on-sale');
export const paymentsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<{ waiting: Payment[]; decided: Payment[] }>(userSub, tenantId, 'payments');
export const jobsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<Job[]>(userSub, tenantId, 'jobs');

export const setGst = (tenantId: string, percent: number) =>
  send(`${base(tenantId)}/gst`, 'PUT', { percent });
export const saveService = (tenantId: string, service: Omit<Service, 'id'>, id?: string) =>
  send(
    `${base(tenantId)}/services${id ? `/${encodeURIComponent(id)}` : ''}`,
    id ? 'PUT' : 'POST',
    service,
  );
export const deleteService = (tenantId: string, id: string) =>
  send(`${base(tenantId)}/services/${encodeURIComponent(id)}`, 'DELETE');
export const saveBreakdown = (
  tenantId: string,
  planId: string,
  breakdown: { serviceIds: string[]; costLines: CostLine[] },
) => send(`${base(tenantId)}/plans/${encodeURIComponent(planId)}`, 'PUT', breakdown);
export const confirmPayment = (tenantId: string, id: string) =>
  send(`${base(tenantId)}/payments/${encodeURIComponent(id)}/confirm`, 'POST');
export const rejectPayment = (tenantId: string, id: string, reason: string) =>
  send(`${base(tenantId)}/payments/${encodeURIComponent(id)}/reject`, 'POST', { reason });
export const assignStep = (tenantId: string, stepId: string, membershipId: string, date: string) =>
  send(`${base(tenantId)}/steps/${encodeURIComponent(stepId)}/assign`, 'POST', {
    membershipId,
    date,
  });

/** What is left of a price that includes GST after GST and every cost line. */
export function profitOf(price: number, gstPercent: number, lines: CostLine[]) {
  const round = (amount: number) => Math.round(amount * 100) / 100;
  const gst = round((price * gstPercent) / (100 + gstPercent));
  const costs = lines.reduce(
    (total, line) =>
      total + (line.kind === 'PERCENT' ? round((price * line.value) / 100) : line.value),
    0,
  );
  return { gst, costs: round(costs), profit: round(price - gst - costs) };
}
