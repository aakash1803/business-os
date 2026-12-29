import { queryOptions } from '@tanstack/react-query';
import { leadKeys } from '@/features/leads/lead-api';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface RevenuePeriod {
  total: number;
  points: { label: string; amount: number }[];
}

export interface Revenue {
  date: string;
  today: string;
  timezone: string;
  day: RevenuePeriod;
  week: RevenuePeriod;
  month: RevenuePeriod;
  year: RevenuePeriod;
  payments: {
    leadId: string;
    phone: string;
    amount: number;
    recordedBy: string | null;
    at: string;
  }[];
}

const rupees = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  maximumFractionDigits: 2,
  minimumFractionDigits: 0,
});

export function formatRupees(amount: number): string {
  return rupees.format(amount);
}

/** An empty date means today, as the business's clock sees it. */
export function revenueQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  date: string,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'revenue', date] as const,
    queryFn: () =>
      apiFetch<Revenue>(
        `/api/tenants/${encodeURIComponent(tenantId)}/leads/revenue${
          date ? `?date=${encodeURIComponent(date)}` : ''
        }`,
      ),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}
