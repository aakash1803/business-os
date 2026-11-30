import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Globe,
  Loader2,
  Plus,
  RefreshCw,
  Trash2,
} from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  createEmptyShift,
  DAY_OF_WEEK_LABELS,
  DAYS_OF_WEEK,
  formatTimeRangeDisplay,
  handleOperatingMutationError,
  MAX_SHIFT_LABEL_LENGTH,
  MAX_SHIFTS_PER_DAY,
  toWeeklyFormValues,
  validateWeeklyScheduleForm,
  type DayFormValue,
  type ShiftFormValue,
} from '@/features/operating/operating-form';
import {
  syncWeeklyScheduleCache,
  weeklyOperatingScheduleQueryOptions,
} from '@/features/operating/operating-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { replaceWeeklyOperatingSchedule } from '@/services/operating-service';
import type { AuthUser } from '@/types/auth';
import type { DayOfWeek } from '@/types/operating';

interface WeeklyScheduleSectionProps {
  tenantId: string;
  userSub: string | undefined;
  canEdit: boolean;
  refreshUser: () => Promise<AuthUser | null>;
}

function createDefaultClosedDays(): DayFormValue[] {
  return DAYS_OF_WEEK.map((dayOfWeek) => ({
    dayOfWeek,
    workingDay: false,
    shifts: [],
  }));
}

export function WeeklyScheduleSection({
  tenantId,
  userSub,
  canEdit,
  refreshUser,
}: WeeklyScheduleSectionProps) {
  const queryClient = useQueryClient();
  const weeklyQuery = useQuery(weeklyOperatingScheduleQueryOptions(userSub, tenantId));

  const [days, setDays] = useState<DayFormValue[]>(() =>
    weeklyQuery.data ? toWeeklyFormValues(weeklyQuery.data) : createDefaultClosedDays(),
  );
  const [isDirty, setIsDirty] = useState(false);
  const [dayErrors, setDayErrors] = useState<Partial<Record<DayOfWeek, string>>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState(false);
  const isSubmittingRef = useRef(false);
  const previousTenantIdRef = useRef(tenantId);

  useEffect(() => {
    if (previousTenantIdRef.current !== tenantId) {
      previousTenantIdRef.current = tenantId;
      setIsDirty(false);
      setDayErrors({});
      setFormError(null);
      setSaveError(null);
      setSaveSuccess(false);
      setDays(
        weeklyQuery.data ? toWeeklyFormValues(weeklyQuery.data) : createDefaultClosedDays(),
      );
      return;
    }

    if (weeklyQuery.data !== undefined && !isDirty) {
      setDays(toWeeklyFormValues(weeklyQuery.data));
    }
  }, [tenantId, weeklyQuery.data, isDirty]);

  const scheduleMutation = useMutation({
    mutationFn: (payload: ReturnType<typeof validateWeeklyScheduleForm> & { valid: true }) =>
      replaceWeeklyOperatingSchedule(tenantId, payload.payload),
    onSuccess: (updatedSchedule) => {
      isSubmittingRef.current = false;
      syncWeeklyScheduleCache(queryClient, userSub, tenantId, updatedSchedule);
      setDays(toWeeklyFormValues(updatedSchedule));
      setIsDirty(false);
      setDayErrors({});
      setFormError(null);
      setSaveError(null);
      setSaveSuccess(true);
    },
    onError: (error) => {
      isSubmittingRef.current = false;
      setSaveSuccess(false);
      void handleOperatingMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to save weekly operating schedule. Please try again.',
      ).then((message) => {
        setSaveError(message);
      });
    },
  });

  function clearFeedbackForDay(dayOfWeek: DayOfWeek) {
    setSaveSuccess(false);
    setSaveError(null);
    setFormError(null);
    setDayErrors((current) => {
      if (!current[dayOfWeek]) {
        return current;
      }
      const next = { ...current };
      delete next[dayOfWeek];
      return next;
    });
  }

  function handleToggleWorkingDay(dayOfWeek: DayOfWeek, workingDay: boolean) {
    setIsDirty(true);
    clearFeedbackForDay(dayOfWeek);
    setDays((current) =>
      current.map((day) => {
        if (day.dayOfWeek !== dayOfWeek) {
          return day;
        }
        return {
          ...day,
          workingDay,
          shifts: workingDay
            ? day.shifts.length > 0
              ? day.shifts
              : [createEmptyShift()]
            : [],
        };
      }),
    );
  }

  function handleAddShift(dayOfWeek: DayOfWeek) {
    setIsDirty(true);
    clearFeedbackForDay(dayOfWeek);
    setDays((current) =>
      current.map((day) => {
        if (day.dayOfWeek !== dayOfWeek || day.shifts.length >= MAX_SHIFTS_PER_DAY) {
          return day;
        }
        return {
          ...day,
          workingDay: true,
          shifts: [...day.shifts, createEmptyShift()],
        };
      }),
    );
  }

  function handleRemoveShift(dayOfWeek: DayOfWeek, shiftIndex: number) {
    setIsDirty(true);
    clearFeedbackForDay(dayOfWeek);
    setDays((current) =>
      current.map((day) => {
        if (day.dayOfWeek !== dayOfWeek) {
          return day;
        }
        return {
          ...day,
          shifts: day.shifts.filter((_, index) => index !== shiftIndex),
        };
      }),
    );
  }

  function handleShiftChange(
    dayOfWeek: DayOfWeek,
    shiftIndex: number,
    field: keyof ShiftFormValue,
    value: string,
  ) {
    setIsDirty(true);
    clearFeedbackForDay(dayOfWeek);
    setDays((current) =>
      current.map((day) => {
        if (day.dayOfWeek !== dayOfWeek) {
          return day;
        }
        return {
          ...day,
          shifts: day.shifts.map((shift, index) =>
            index === shiftIndex ? { ...shift, [field]: value } : shift,
          ),
        };
      }),
    );
  }

  function handleResetChanges() {
    if (!weeklyQuery.data) {
      return;
    }
    setDays(toWeeklyFormValues(weeklyQuery.data));
    setIsDirty(false);
    setDayErrors({});
    setFormError(null);
    setSaveError(null);
    setSaveSuccess(false);
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canEdit || scheduleMutation.isPending || isSubmittingRef.current) {
      return;
    }

    const validation = validateWeeklyScheduleForm(days);
    if (!validation.valid) {
      setDayErrors(validation.dayErrors);
      setFormError(validation.formError);
      setSaveSuccess(false);
      setSaveError(null);
      return;
    }

    setDayErrors({});
    setFormError(null);
    setSaveError(null);
    setSaveSuccess(false);
    isSubmittingRef.current = true;
    scheduleMutation.mutate(validation);
  }

  const schedule = weeklyQuery.data;

  return (
    <Card>
      <CardHeader>
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <CardTitle className="flex items-center gap-2 text-lg">
              <Clock className="h-5 w-5 text-slate-600" />
              Weekly Operating Schedule
            </CardTitle>
            <CardDescription className="mt-1">
              Configure regular weekly working days, holidays, and shifts for this workspace.
            </CardDescription>
          </div>
          {schedule ? (
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant="outline" className="gap-1.5 font-normal">
                <Globe className="h-3.5 w-3.5 text-slate-500" />
                Timezone: {schedule.timezone}
              </Badge>
              <Link
                to={`/workspaces/${tenantId}/settings`}
                className="text-xs font-medium text-primary underline-offset-4 hover:underline"
              >
                Manage timezone
              </Link>
            </div>
          ) : null}
        </div>
      </CardHeader>

      <CardContent>
        {weeklyQuery.isLoading ? (
          <div className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Loading weekly operating schedule...</span>
          </div>
        ) : weeklyQuery.isError ? (
          <div className="flex flex-col items-start gap-3 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900">
            <div className="flex items-start gap-2">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
              <span>
                {getErrorMessage(
                  weeklyQuery.error,
                  'Unable to load weekly operating schedule right now.',
                )}
              </span>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(weeklyQuery.error, weeklyQuery.refetch, refreshUser)
              }
            >
              <RefreshCw className="mr-2 h-3.5 w-3.5" />
              Retry
            </Button>
          </div>
        ) : schedule ? (
          <div className="space-y-5">
            {!schedule.configured ? (
              <div className="rounded-lg border border-blue-200 bg-blue-50 px-4 py-3 text-sm text-blue-900">
                {canEdit
                  ? 'No weekly operating schedule has been saved yet. Enable your working days and save to configure business hours.'
                  : 'No weekly operating schedule has been configured for this workspace yet.'}
              </div>
            ) : null}

            {canEdit ? (
              <form onSubmit={handleSubmit} noValidate className="space-y-4">
                {formError ? (
                  <div
                    role="alert"
                    className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
                  >
                    <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                    <span>{formError}</span>
                  </div>
                ) : null}

                {saveError ? (
                  <div
                    role="alert"
                    className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
                  >
                    <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                    <span>{saveError}</span>
                  </div>
                ) : null}

                {saveSuccess ? (
                  <div
                    role="status"
                    className="flex items-start gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900"
                  >
                    <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
                    <span>Weekly operating schedule saved.</span>
                  </div>
                ) : null}

                <div className="space-y-3">
                  {days.map((day) => {
                    const dayLabel = DAY_OF_WEEK_LABELS[day.dayOfWeek];
                    const dayError = dayErrors[day.dayOfWeek];
                    const canAddShift =
                      day.shifts.length < MAX_SHIFTS_PER_DAY && !scheduleMutation.isPending;

                    return (
                      <div
                        key={day.dayOfWeek}
                        className={cn(
                          'rounded-lg border p-4 transition-colors',
                          dayError
                            ? 'border-red-300 bg-red-50/40'
                            : 'border-slate-200 bg-white',
                        )}
                      >
                        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                          <div className="flex items-center gap-3">
                            <input
                              id={`working-${day.dayOfWeek}`}
                              type="checkbox"
                              checked={day.workingDay}
                              disabled={scheduleMutation.isPending}
                              onChange={(event) =>
                                handleToggleWorkingDay(day.dayOfWeek, event.target.checked)
                              }
                              className="h-4 w-4 rounded border-slate-300 text-primary focus:ring-2 focus:ring-ring"
                            />
                            <label
                              htmlFor={`working-${day.dayOfWeek}`}
                              className="text-sm font-semibold text-slate-900"
                            >
                              {dayLabel}
                            </label>
                            <Badge variant={day.workingDay ? 'secondary' : 'outline'}>
                              {day.workingDay ? 'Open' : 'Closed'}
                            </Badge>
                          </div>

                          {day.workingDay ? (
                            <Button
                              type="button"
                              variant="outline"
                              size="sm"
                              disabled={!canAddShift}
                              onClick={() => handleAddShift(day.dayOfWeek)}
                            >
                              <Plus className="mr-1.5 h-3.5 w-3.5" />
                              Add shift
                            </Button>
                          ) : (
                            <span className="text-xs text-muted-foreground">
                              Regular weekly holiday
                            </span>
                          )}
                        </div>

                        {day.workingDay ? (
                          <div className="mt-3 space-y-2.5">
                            {day.shifts.length === 0 ? (
                              <p className="text-xs text-muted-foreground">
                                Add at least one operating shift for {dayLabel}.
                              </p>
                            ) : (
                              day.shifts.map((shift, shiftIndex) => (
                                <div
                                  key={`${day.dayOfWeek}-shift-${shiftIndex}`}
                                  className="grid grid-cols-1 gap-2 rounded-md border border-slate-200 bg-slate-50/70 p-3 sm:grid-cols-[1.4fr_1fr_1fr_auto] sm:items-end"
                                >
                                  <div>
                                    <label
                                      htmlFor={`${day.dayOfWeek}-label-${shiftIndex}`}
                                      className="mb-1 block text-xs font-medium text-slate-700"
                                    >
                                      Shift label (optional)
                                    </label>
                                    <input
                                      id={`${day.dayOfWeek}-label-${shiftIndex}`}
                                      type="text"
                                      maxLength={MAX_SHIFT_LABEL_LENGTH}
                                      value={shift.label}
                                      disabled={scheduleMutation.isPending}
                                      placeholder="e.g. Morning shift"
                                      onChange={(event) =>
                                        handleShiftChange(
                                          day.dayOfWeek,
                                          shiftIndex,
                                          'label',
                                          event.target.value,
                                        )
                                      }
                                      className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                                    />
                                  </div>

                                  <div>
                                    <label
                                      htmlFor={`${day.dayOfWeek}-open-${shiftIndex}`}
                                      className="mb-1 block text-xs font-medium text-slate-700"
                                    >
                                      Opens at
                                    </label>
                                    <input
                                      id={`${day.dayOfWeek}-open-${shiftIndex}`}
                                      type="time"
                                      value={shift.openTime}
                                      disabled={scheduleMutation.isPending}
                                      onChange={(event) =>
                                        handleShiftChange(
                                          day.dayOfWeek,
                                          shiftIndex,
                                          'openTime',
                                          event.target.value,
                                        )
                                      }
                                      className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                                    />
                                  </div>

                                  <div>
                                    <label
                                      htmlFor={`${day.dayOfWeek}-close-${shiftIndex}`}
                                      className="mb-1 block text-xs font-medium text-slate-700"
                                    >
                                      Closes at
                                    </label>
                                    <input
                                      id={`${day.dayOfWeek}-close-${shiftIndex}`}
                                      type="time"
                                      value={shift.closeTime}
                                      disabled={scheduleMutation.isPending}
                                      onChange={(event) =>
                                        handleShiftChange(
                                          day.dayOfWeek,
                                          shiftIndex,
                                          'closeTime',
                                          event.target.value,
                                        )
                                      }
                                      className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                                    />
                                  </div>

                                  <Button
                                    type="button"
                                    variant="ghost"
                                    size="sm"
                                    disabled={scheduleMutation.isPending}
                                    aria-label={`Remove shift ${shiftIndex + 1} on ${dayLabel}`}
                                    onClick={() => handleRemoveShift(day.dayOfWeek, shiftIndex)}
                                    className="text-slate-600 hover:text-red-700"
                                  >
                                    <Trash2 className="h-4 w-4 sm:mr-1" />
                                    <span>Remove</span>
                                  </Button>
                                </div>
                              ))
                            )}

                            {day.shifts.length >= MAX_SHIFTS_PER_DAY ? (
                              <p className="text-xs text-muted-foreground">
                                Maximum {MAX_SHIFTS_PER_DAY} shifts reached for {dayLabel}.
                              </p>
                            ) : null}
                          </div>
                        ) : null}

                        {dayError ? (
                          <p className="mt-2 text-xs font-medium text-red-700">{dayError}</p>
                        ) : null}
                      </div>
                    );
                  })}
                </div>

                <div className="flex flex-wrap items-center justify-end gap-2 pt-2">
                  {isDirty ? (
                    <Button
                      type="button"
                      variant="outline"
                      disabled={scheduleMutation.isPending}
                      onClick={handleResetChanges}
                    >
                      Reset changes
                    </Button>
                  ) : null}
                  <Button type="submit" disabled={scheduleMutation.isPending}>
                    {scheduleMutation.isPending ? (
                      <>
                        <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                        Saving schedule...
                      </>
                    ) : (
                      'Save weekly schedule'
                    )}
                  </Button>
                </div>
              </form>
            ) : (
              <div className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white">
                {days.map((day) => {
                  const dayLabel = DAY_OF_WEEK_LABELS[day.dayOfWeek];
                  return (
                    <div
                      key={day.dayOfWeek}
                      className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:justify-between"
                    >
                      <div className="flex items-center gap-3">
                        <span className="min-w-28 text-sm font-medium text-slate-900">
                          {dayLabel}
                        </span>
                        <Badge variant={day.workingDay ? 'secondary' : 'outline'}>
                          {day.workingDay ? 'Open' : 'Closed'}
                        </Badge>
                      </div>

                      <div className="flex flex-wrap items-center gap-2 text-sm text-slate-700">
                        {day.workingDay && day.shifts.length > 0 ? (
                          day.shifts.map((shift, shiftIndex) => (
                            <span
                              key={`${day.dayOfWeek}-readonly-${shiftIndex}`}
                              className="rounded-md bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-800"
                            >
                              {shift.label ? `${shift.label}: ` : ''}
                              {formatTimeRangeDisplay(shift.openTime, shift.closeTime)}
                            </span>
                          ))
                        ) : (
                          <span className="text-xs text-muted-foreground">Closed all day</span>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        ) : null}
      </CardContent>
    </Card>
  );
}
