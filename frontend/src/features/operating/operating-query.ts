import { queryOptions, type QueryClient } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import {
  getWeeklyOperatingSchedule,
  listOperatingScheduleExceptions,
} from '@/services/operating-service';
import type { ExceptionListParams, WeeklyOperatingSchedule } from '@/types/operating';

export function normalizeExceptionListParams(params: ExceptionListParams = {}) {
  return {
    fromDate: params.fromDate?.trim() ?? '',
    toDate: params.toDate?.trim() ?? '',
  } as const;
}

export const operatingKeys = {
  tenantScope: (userSub?: string | null, tenantId?: string | null) =>
    ['operatingSchedule', userSub ?? null, tenantId ?? null] as const,
  weekly: (userSub?: string | null, tenantId?: string | null) =>
    ['operatingSchedule', userSub ?? null, tenantId ?? null, 'weekly'] as const,
  exceptionsRoot: (userSub?: string | null, tenantId?: string | null) =>
    ['operatingSchedule', userSub ?? null, tenantId ?? null, 'exceptions'] as const,
  exceptions: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    params: ExceptionListParams = {},
  ) =>
    [
      'operatingSchedule',
      userSub ?? null,
      tenantId ?? null,
      'exceptions',
      normalizeExceptionListParams(params),
    ] as const,
};

export function weeklyOperatingScheduleQueryOptions(
  userSub?: string | null,
  tenantId?: string | null,
) {
  return queryOptions({
    queryKey: operatingKeys.weekly(userSub, tenantId),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return getWeeklyOperatingSchedule(tenantId);
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function operatingExceptionsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  params: ExceptionListParams = {},
) {
  const normalized = normalizeExceptionListParams(params);
  return queryOptions({
    queryKey: operatingKeys.exceptions(userSub, tenantId, params),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listOperatingScheduleExceptions(tenantId, {
        fromDate: normalized.fromDate || undefined,
        toDate: normalized.toDate || undefined,
      });
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function syncWeeklyScheduleCache(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  schedule: WeeklyOperatingSchedule,
): void {
  queryClient.setQueryData(operatingKeys.weekly(userSub, tenantId), schedule);
}

export function invalidateOperatingExceptions(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: operatingKeys.exceptionsRoot(userSub, tenantId),
  });
}
