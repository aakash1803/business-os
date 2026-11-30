import { apiFetch } from '@/services/api-client';
import type {
  ExceptionListParams,
  OperatingScheduleException,
  ReplaceWeeklyOperatingScheduleRequest,
  SaveOperatingScheduleExceptionRequest,
  WeeklyOperatingSchedule,
} from '@/types/operating';

function operatingScheduleBase(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}/operating-schedule`;
}

export function getWeeklyOperatingSchedule(tenantId: string): Promise<WeeklyOperatingSchedule> {
  return apiFetch<WeeklyOperatingSchedule>(operatingScheduleBase(tenantId));
}

export function replaceWeeklyOperatingSchedule(
  tenantId: string,
  input: ReplaceWeeklyOperatingScheduleRequest,
): Promise<WeeklyOperatingSchedule> {
  return apiFetch<WeeklyOperatingSchedule>(operatingScheduleBase(tenantId), {
    method: 'PUT',
    body: JSON.stringify({ days: input.days }),
  });
}

export function listOperatingScheduleExceptions(
  tenantId: string,
  params: ExceptionListParams = {},
): Promise<OperatingScheduleException[]> {
  const query = new URLSearchParams();
  if (params.fromDate) {
    query.set('fromDate', params.fromDate);
  }
  if (params.toDate) {
    query.set('toDate', params.toDate);
  }

  const queryString = query.toString();
  const base = `${operatingScheduleBase(tenantId)}/exceptions`;
  return apiFetch<OperatingScheduleException[]>(
    queryString.length > 0 ? `${base}?${queryString}` : base,
  );
}

export function getOperatingScheduleException(
  tenantId: string,
  exceptionId: string,
): Promise<OperatingScheduleException> {
  return apiFetch<OperatingScheduleException>(
    `${operatingScheduleBase(tenantId)}/exceptions/${encodeURIComponent(exceptionId)}`,
  );
}

export function createOperatingScheduleException(
  tenantId: string,
  input: SaveOperatingScheduleExceptionRequest,
): Promise<OperatingScheduleException> {
  return apiFetch<OperatingScheduleException>(`${operatingScheduleBase(tenantId)}/exceptions`, {
    method: 'POST',
    body: JSON.stringify({
      exceptionDate: input.exceptionDate,
      exceptionType: input.exceptionType,
      reason: input.reason,
      shifts: input.shifts,
    }),
  });
}

export function updateOperatingScheduleException(
  tenantId: string,
  exceptionId: string,
  input: SaveOperatingScheduleExceptionRequest,
): Promise<OperatingScheduleException> {
  return apiFetch<OperatingScheduleException>(
    `${operatingScheduleBase(tenantId)}/exceptions/${encodeURIComponent(exceptionId)}`,
    {
      method: 'PUT',
      body: JSON.stringify({
        exceptionDate: input.exceptionDate,
        exceptionType: input.exceptionType,
        reason: input.reason,
        shifts: input.shifts,
      }),
    },
  );
}

export function deleteOperatingScheduleException(
  tenantId: string,
  exceptionId: string,
): Promise<void> {
  return apiFetch<void>(
    `${operatingScheduleBase(tenantId)}/exceptions/${encodeURIComponent(exceptionId)}`,
    {
      method: 'DELETE',
    },
  );
}
