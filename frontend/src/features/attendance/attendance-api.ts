import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface MyAttendance {
  checkInAt: string | null;
  checkOutAt: string | null;
  timezone: string;
}

export interface DailyAttendance {
  date: string;
  today: string;
  timezone: string;
  entries: {
    membershipId: string;
    name: string;
    email: string;
    sessions: { checkInAt: string; checkOutAt: string | null }[];
  }[];
}

export interface AttendanceHistory {
  month: string;
  currentMonth: string;
  timezone: string;
  days: { date: string; sessions: { checkInAt: string; checkOutAt: string | null }[] }[];
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/attendance`;

export function myAttendanceQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: ['attendance', userSub ?? null, tenantId, 'me'] as const,
    queryFn: () => apiFetch<MyAttendance>(`${base(tenantId)}/me`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

/** An empty date means today, as the business's clock sees it. */
export function dailyAttendanceQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  date: string,
) {
  return queryOptions({
    queryKey: ['attendance', userSub ?? null, tenantId, 'day', date] as const,
    queryFn: () =>
      apiFetch<DailyAttendance>(
        date ? `${base(tenantId)}?date=${encodeURIComponent(date)}` : base(tenantId),
      ),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

/** An empty month means the current one. */
export function myAttendanceHistoryQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  month: string,
) {
  return queryOptions({
    queryKey: ['attendance', userSub ?? null, tenantId, 'history', month] as const,
    queryFn: () =>
      apiFetch<AttendanceHistory>(
        month
          ? `${base(tenantId)}/me/history?month=${encodeURIComponent(month)}`
          : `${base(tenantId)}/me/history`,
      ),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function recordAttendance(
  tenantId: string,
  action: 'check-in' | 'check-out',
): Promise<MyAttendance> {
  return apiFetch<MyAttendance>(`${base(tenantId)}/${action}`, { method: 'POST' });
}

export function formatClockTime(value: string, timeZone: string): string {
  return new Date(value).toLocaleTimeString('en-IN', {
    hour: 'numeric',
    minute: '2-digit',
    timeZone,
  });
}
