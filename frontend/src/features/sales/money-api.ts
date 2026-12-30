import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface Earning {
  id: string;
  source: string;
  amount: number;
  earnedOn: string;
  paidOn: string | null;
}

export interface MyEarnings {
  today: number;
  month: number;
  year: number;
  pending: number;
  paid: number;
  earnings: Earning[];
}

export interface Owed {
  approvals: { taskId: string; name: string; title: string; date: string; amount: number }[];
  due: { membershipId: string; name: string; amount: number; earnings: Earning[] }[];
  paid: { name: string; amount: number; paidOn: string }[];
}

export interface Totals {
  sales: number;
  revenue: number;
  gst: number;
  costs: number;
  incentives: number;
  profit: number;
}

export interface Profit {
  from: string;
  to: string;
  totals: Totals;
  taskIncentives: number;
  net: number;
  withoutPlan: number;
  byService: { name: string; totals: Totals }[];
  byEmployee: { name: string; totals: Totals }[];
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}`;
const post = (path: string, body: unknown) =>
  apiFetch<void>(path, { method: 'POST', body: JSON.stringify(body) });

export const moneyKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['money', userSub ?? null, tenantId] as const,
};

function query<T>(userSub: string | null | undefined, tenantId: string, path: string) {
  return queryOptions({
    queryKey: [...moneyKeys.all(userSub, tenantId), path] as const,
    queryFn: () => apiFetch<T>(`${base(tenantId)}/${path}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export const myEarningsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<MyEarnings>(userSub, tenantId, 'incentives/mine');
export const owedQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<Owed>(userSub, tenantId, 'incentives');
/** Empty dates mean this month so far. */
export const profitQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  from: string,
  to: string,
) => {
  const params = new URLSearchParams({ ...(from && { from }), ...(to && { to }) });
  return query<Profit>(userSub, tenantId, `profit?${params}`);
};

export const decideIncentive = (
  tenantId: string,
  taskId: string,
  decision: 'APPROVED' | 'DECLINED',
) => post(`${base(tenantId)}/incentives/tasks/${encodeURIComponent(taskId)}`, { decision });
export const payIncentives = (tenantId: string, membershipId: string, incentiveIds: string[]) =>
  post(`${base(tenantId)}/incentives/payouts`, { membershipId, incentiveIds });
