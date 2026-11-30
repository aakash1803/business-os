import type { QueryClient } from '@tanstack/react-query';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  DayOfWeek,
  OperatingDayScheduleInput,
  OperatingExceptionType,
  OperatingScheduleException,
  OperatingShift,
  OperatingShiftInput,
  ReplaceWeeklyOperatingScheduleRequest,
  SaveOperatingScheduleExceptionRequest,
  WeeklyOperatingSchedule,
} from '@/types/operating';

export const DAYS_OF_WEEK: readonly DayOfWeek[] = [
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY',
  'SUNDAY',
];

export const DAY_OF_WEEK_LABELS: Record<DayOfWeek, string> = {
  MONDAY: 'Monday',
  TUESDAY: 'Tuesday',
  WEDNESDAY: 'Wednesday',
  THURSDAY: 'Thursday',
  FRIDAY: 'Friday',
  SATURDAY: 'Saturday',
  SUNDAY: 'Sunday',
};

export const EXCEPTION_TYPE_LABELS: Record<OperatingExceptionType, string> = {
  CLOSED: 'Closed',
  MODIFIED_HOURS: 'Modified hours',
};

export const MAX_SHIFTS_PER_DAY = 10;
export const MAX_SHIFT_LABEL_LENGTH = 64;
export const MAX_EXCEPTION_REASON_LENGTH = 255;

const TIME_PATTERN = /^([01]\d|2[0-3]):([0-5]\d)(?::([0-5]\d))?$/;

export interface ShiftFormValue {
  label: string;
  openTime: string;
  closeTime: string;
}

export interface DayFormValue {
  dayOfWeek: DayOfWeek;
  workingDay: boolean;
  shifts: ShiftFormValue[];
}

export interface ExceptionFormValue {
  exceptionDate: string;
  exceptionType: OperatingExceptionType;
  reason: string;
  shifts: ShiftFormValue[];
}

export function createEmptyShift(): ShiftFormValue {
  return {
    label: '',
    openTime: '09:00',
    closeTime: '17:00',
  };
}

export function toTimeInputValue(timeString: string): string {
  const match = TIME_PATTERN.exec(timeString.trim());
  if (!match) {
    return timeString;
  }
  return `${match[1]}:${match[2]}`;
}

export function formatTimeRangeDisplay(openTime: string, closeTime: string): string {
  return `${toTimeInputValue(openTime)} – ${toTimeInputValue(closeTime)}`;
}

function toSeconds(timeValue: string): number | null {
  const match = TIME_PATTERN.exec(timeValue.trim());
  if (!match) {
    return null;
  }
  const hours = Number(match[1]);
  const minutes = Number(match[2]);
  const seconds = match[3] ? Number(match[3]) : 0;
  return hours * 3600 + minutes * 60 + seconds;
}

function normalizeOptionalText(value: string): string | null {
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
}

export function toShiftFormValue(shift: OperatingShift): ShiftFormValue {
  return {
    label: shift.label ?? '',
    openTime: toTimeInputValue(shift.openTime),
    closeTime: toTimeInputValue(shift.closeTime),
  };
}

export function toWeeklyFormValues(schedule: WeeklyOperatingSchedule): DayFormValue[] {
  const byDay = new Map(schedule.days.map((day) => [day.dayOfWeek, day]));
  return DAYS_OF_WEEK.map((dayOfWeek) => {
    const existing = byDay.get(dayOfWeek);
    if (!existing) {
      return {
        dayOfWeek,
        workingDay: false,
        shifts: [],
      };
    }
    return {
      dayOfWeek,
      workingDay: existing.workingDay,
      shifts: existing.shifts.map(toShiftFormValue),
    };
  });
}

export function toExceptionFormValues(
  exception?: OperatingScheduleException,
): ExceptionFormValue {
  if (!exception) {
    return {
      exceptionDate: '',
      exceptionType: 'CLOSED',
      reason: '',
      shifts: [],
    };
  }
  return {
    exceptionDate: exception.exceptionDate,
    exceptionType: exception.exceptionType,
    reason: exception.reason ?? '',
    shifts: exception.shifts.map(toShiftFormValue),
  };
}

function validateShiftList(
  rawShifts: readonly ShiftFormValue[],
  expectsShifts: boolean,
  emptyExpectedError: string,
  nonEmptyExpectedError: string,
  contextLabel: string,
): { valid: true; shifts: OperatingShiftInput[] } | { valid: false; error: string } {
  if (!expectsShifts) {
    if (rawShifts.length > 0) {
      return { valid: false, error: emptyExpectedError };
    }
    return { valid: true, shifts: [] };
  }

  if (rawShifts.length === 0) {
    return { valid: false, error: nonEmptyExpectedError };
  }

  if (rawShifts.length > MAX_SHIFTS_PER_DAY) {
    return {
      valid: false,
      error: `Maximum ${MAX_SHIFTS_PER_DAY} shifts allowed for ${contextLabel}.`,
    };
  }

  const parsed: Array<{
    label: string | null;
    openTime: string;
    closeTime: string;
    openSec: number;
    closeSec: number;
  }> = [];

  for (const shift of rawShifts) {
    const label = normalizeOptionalText(shift.label);
    if (label !== null && label.length > MAX_SHIFT_LABEL_LENGTH) {
      return {
        valid: false,
        error: `Shift label must not exceed ${MAX_SHIFT_LABEL_LENGTH} characters on ${contextLabel}.`,
      };
    }

    const openTrimmed = shift.openTime.trim();
    const closeTrimmed = shift.closeTime.trim();
    const openSec = toSeconds(openTrimmed);
    const closeSec = toSeconds(closeTrimmed);

    if (openSec === null || closeSec === null) {
      return {
        valid: false,
        error: `Enter valid opening and closing times (HH:MM) for ${contextLabel}.`,
      };
    }

    if (openSec >= closeSec) {
      return {
        valid: false,
        error: `Opening time must be earlier than closing time on ${contextLabel}.`,
      };
    }

    parsed.push({
      label,
      openTime: toTimeInputValue(openTrimmed),
      closeTime: toTimeInputValue(closeTrimmed),
      openSec,
      closeSec,
    });
  }

  parsed.sort((a, b) => a.openSec - b.openSec || a.closeSec - b.closeSec);

  for (let i = 1; i < parsed.length; i += 1) {
    const prev = parsed[i - 1];
    const curr = parsed[i];
    // Consecutive shifts (curr.openSec === prev.closeSec) are valid; overlaps fail.
    if (curr.openSec < prev.closeSec) {
      return {
        valid: false,
        error: `Shifts cannot overlap on ${contextLabel}.`,
      };
    }
  }

  return {
    valid: true,
    shifts: parsed.map(({ label, openTime, closeTime }) => ({
      label,
      openTime,
      closeTime,
    })),
  };
}

export function validateWeeklyScheduleForm(
  days: readonly DayFormValue[],
):
  | { valid: true; payload: ReplaceWeeklyOperatingScheduleRequest }
  | { valid: false; dayErrors: Partial<Record<DayOfWeek, string>>; formError: string | null } {
  if (days.length !== DAYS_OF_WEEK.length) {
    return {
      valid: false,
      dayErrors: {},
      formError: 'All seven days (Monday through Sunday) must be configured.',
    };
  }

  const seen = new Set<DayOfWeek>();
  const dayErrors: Partial<Record<DayOfWeek, string>> = {};
  const validatedDays: OperatingDayScheduleInput[] = [];

  for (const day of days) {
    if (seen.has(day.dayOfWeek)) {
      return {
        valid: false,
        dayErrors,
        formError: `Duplicate entry for ${DAY_OF_WEEK_LABELS[day.dayOfWeek]}.`,
      };
    }
    seen.add(day.dayOfWeek);

    const dayLabel = DAY_OF_WEEK_LABELS[day.dayOfWeek];
    const shiftCheck = validateShiftList(
      day.shifts,
      day.workingDay,
      `${dayLabel} is marked as closed and must not contain shifts.`,
      `${dayLabel} is marked as a working day and requires at least one shift.`,
      dayLabel,
    );

    if (!shiftCheck.valid) {
      dayErrors[day.dayOfWeek] = shiftCheck.error;
    } else {
      validatedDays.push({
        dayOfWeek: day.dayOfWeek,
        workingDay: day.workingDay,
        shifts: shiftCheck.shifts,
      });
    }
  }

  if (Object.keys(dayErrors).length > 0) {
    return {
      valid: false,
      dayErrors,
      formError: 'Please resolve the highlighted day schedule validation errors.',
    };
  }

  return {
    valid: true,
    payload: { days: validatedDays },
  };
}

export function validateExceptionForm(
  value: ExceptionFormValue,
):
  | { valid: true; payload: SaveOperatingScheduleExceptionRequest }
  | { valid: false; error: string } {
  const exceptionDate = value.exceptionDate.trim();
  if (!/^\d{4}-\d{2}-\d{2}$/.test(exceptionDate)) {
    return { valid: false, error: 'Please select a valid exception date.' };
  }

  const reason = normalizeOptionalText(value.reason);
  if (reason !== null && reason.length > MAX_EXCEPTION_REASON_LENGTH) {
    return {
      valid: false,
      error: `Reason must not exceed ${MAX_EXCEPTION_REASON_LENGTH} characters.`,
    };
  }

  const expectsShifts = value.exceptionType === 'MODIFIED_HOURS';
  const shiftCheck = validateShiftList(
    value.shifts,
    expectsShifts,
    'Closed exceptions must not include shifts.',
    'Modified hours exceptions require at least one shift.',
    exceptionDate,
  );

  if (!shiftCheck.valid) {
    return { valid: false, error: shiftCheck.error };
  }

  return {
    valid: true,
    payload: {
      exceptionDate,
      exceptionType: value.exceptionType,
      reason,
      shifts: shiftCheck.shifts,
    },
  };
}

export async function handleOperatingMutationError(
  error: unknown,
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  refreshUser: () => Promise<AuthUser | null>,
  fallbackMessage: string,
): Promise<string> {
  const status = getErrorStatus(error);
  if (status === 401) {
    try {
      await refreshUser();
    } catch {
      // AuthContext handles session expiration cleanly.
    }
    return 'Your session has expired. Please sign in again.';
  }

  if (status === 403 || status === 404) {
    void queryClient.invalidateQueries({
      queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
    });
    void queryClient.invalidateQueries({
      queryKey: workspacesQueryOptions(userSub).queryKey,
    });
  }

  if (status === 403) {
    return getErrorMessage(
      error,
      'You do not have permission to update operating configuration.',
    );
  }
  if (status === 409) {
    return getErrorMessage(error, 'An exception already exists for this date.');
  }
  if (status === 400) {
    return getErrorMessage(error, 'Please review the entered schedule details and try again.');
  }
  return getErrorMessage(error, fallbackMessage);
}
