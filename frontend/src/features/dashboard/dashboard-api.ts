import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface Dashboard {
  today: string;
  money: {
    days: { date: string; amount: number; sales: number }[];
    byService: { name: string; amount: number }[];
  } | null;
  leads: {
    stages: { name: string; category: string; count: number }[];
    added: number;
    addedBefore: number;
  } | null;
  calls: { date: string; count: number }[];
  recent: { type: string; phone: string; text: string | null; by: string | null; at: string }[] | null;
}

/** How often an open dashboard asks again. */
export const LIVE_MS = 30_000;

export const dashboardQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  queryOptions({
    queryKey: ['dashboard', userSub ?? null, tenantId] as const,
    queryFn: () =>
      apiFetch<Dashboard>(`/api/tenants/${encodeURIComponent(tenantId)}/dashboard`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
    refetchInterval: LIVE_MS,
  });
