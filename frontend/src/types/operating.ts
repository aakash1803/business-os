export type DayOfWeek =
  | 'MONDAY'
  | 'TUESDAY'
  | 'WEDNESDAY'
  | 'THURSDAY'
  | 'FRIDAY'
  | 'SATURDAY'
  | 'SUNDAY';

export type OperatingExceptionType = 'CLOSED' | 'MODIFIED_HOURS';

export interface OperatingShift {
  id: string;
  shiftIndex: number;
  label: string | null;
  openTime: string;
  closeTime: string;
}

export interface OperatingDaySchedule {
  dayOfWeek: DayOfWeek;
  workingDay: boolean;
  shifts: OperatingShift[];
}

export interface WeeklyOperatingSchedule {
  tenantId: string;
  timezone: string;
  configured: boolean;
  days: OperatingDaySchedule[];
}

export interface OperatingShiftInput {
  label: string | null;
  openTime: string;
  closeTime: string;
}

export interface OperatingDayScheduleInput {
  dayOfWeek: DayOfWeek;
  workingDay: boolean;
  shifts: OperatingShiftInput[];
}

export interface ReplaceWeeklyOperatingScheduleRequest {
  days: OperatingDayScheduleInput[];
}

export interface OperatingScheduleException {
  id: string;
  tenantId: string;
  exceptionDate: string;
  exceptionType: OperatingExceptionType;
  reason: string | null;
  shifts: OperatingShift[];
  createdAt: string;
  updatedAt: string;
}

export interface SaveOperatingScheduleExceptionRequest {
  exceptionDate: string;
  exceptionType: OperatingExceptionType;
  reason: string | null;
  shifts: OperatingShiftInput[];
}

export interface ExceptionListParams {
  fromDate?: string;
  toDate?: string;
}
