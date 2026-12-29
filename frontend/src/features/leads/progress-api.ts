import { queryOptions } from '@tanstack/react-query';
import { leadKeys, type CallOutcome, type Lead, type TodayList } from '@/features/leads/lead-api';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface TeamProgress {
  date: string;
  today: string;
  timezone: string;
  employees: {
    membershipId: string;
    name: string;
    checkInAt: string | null;
    checkOutAt: string | null;
    assigned: number;
    done: number;
    pending: number;
    overdue: number | null;
    converted: number;
    calls: number;
    outcomes: Partial<Record<CallOutcome, number>>;
  }[];
}

export interface EmployeeProgress {
  date: string;
  today: string;
  timezone: string;
  name: string;
  items: {
    kind: TodayList['items'][number]['kind'];
    done: boolean;
    lead: Lead;
    outcome: CallOutcome | null;
    note: string | null;
    calledAt: string | null;
  }[];
}

const base = (tenantId: string) =>
  `/api/tenants/${encodeURIComponent(tenantId)}/leads/progress`;
const onDate = (date: string) => (date ? `?date=${encodeURIComponent(date)}` : '');

/** An empty date means today, as the business's clock sees it. */
export function teamProgressQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  date: string,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'progress', date] as const,
    queryFn: () => apiFetch<TeamProgress>(`${base(tenantId)}${onDate(date)}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function employeeProgressQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  membershipId: string,
  date: string,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'progress', date, membershipId] as const,
    queryFn: () =>
      apiFetch<EmployeeProgress>(
        `${base(tenantId)}/${encodeURIComponent(membershipId)}${onDate(date)}`,
      ),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

/** The signed-in employee's own list for a day. */
export function myHistoryQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  date: string,
) {
  return queryOptions({
    queryKey: [...leadKeys.all(userSub, tenantId), 'history', date] as const,
    queryFn: () =>
      apiFetch<EmployeeProgress>(
        `/api/tenants/${encodeURIComponent(tenantId)}/leads/history${onDate(date)}`,
      ),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}
