import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  CalendarOff,
  CheckCircle2,
  Loader2,
  Pencil,
  Plus,
  RefreshCw,
  Trash2,
} from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  createEmptyShift,
  EXCEPTION_TYPE_LABELS,
  formatTimeRangeDisplay,
  handleOperatingMutationError,
  MAX_EXCEPTION_REASON_LENGTH,
  MAX_SHIFT_LABEL_LENGTH,
  MAX_SHIFTS_PER_DAY,
  toExceptionFormValues,
  validateExceptionForm,
  type ExceptionFormValue,
  type ShiftFormValue,
} from '@/features/operating/operating-form';
import {
  invalidateOperatingExceptions,
  operatingExceptionsQueryOptions,
} from '@/features/operating/operating-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import {
  createOperatingScheduleException,
  deleteOperatingScheduleException,
  updateOperatingScheduleException,
} from '@/services/operating-service';
import type { AuthUser } from '@/types/auth';
import type { OperatingExceptionType, OperatingScheduleException } from '@/types/operating';

interface ScheduleExceptionsSectionProps {
  tenantId: string;
  userSub: string | undefined;
  canEdit: boolean;
  refreshUser: () => Promise<AuthUser | null>;
}

export function ScheduleExceptionsSection({
  tenantId,
  userSub,
  canEdit,
  refreshUser,
}: ScheduleExceptionsSectionProps) {
  const queryClient = useQueryClient();
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');

  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingExceptionId, setEditingExceptionId] = useState<string | null>(null);
  const [formValues, setFormValues] = useState<ExceptionFormValue>(() => toExceptionFormValues());
  const [formError, setFormError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

  const isSubmittingRef = useRef(false);
  const previousTenantIdRef = useRef(tenantId);

  useEffect(() => {
    if (previousTenantIdRef.current !== tenantId) {
      previousTenantIdRef.current = tenantId;
      setFromDate('');
      setToDate('');
      setIsFormOpen(false);
      setEditingExceptionId(null);
      setFormValues(toExceptionFormValues());
      setFormError(null);
      setActionError(null);
      setActionSuccess(null);
      setConfirmDeleteId(null);
    }
  }, [tenantId]);

  const isDateRangeInvalid = Boolean(fromDate && toDate && fromDate > toDate);
  const baseQueryOptions = operatingExceptionsQueryOptions(userSub, tenantId, {
    fromDate,
    toDate,
  });
  const exceptionsQuery = useQuery({
    ...baseQueryOptions,
    enabled: Boolean(userSub && tenantId) && !isDateRangeInvalid,
  });

  const saveMutation = useMutation({
    mutationFn: async (
      params: {
        mode: 'create' | 'edit';
        exceptionId: string | null;
        payload: ReturnType<typeof validateExceptionForm> & { valid: true };
      },
    ) => {
      if (params.mode === 'edit' && params.exceptionId) {
        return updateOperatingScheduleException(
          tenantId,
          params.exceptionId,
          params.payload.payload,
        );
      }
      return createOperatingScheduleException(tenantId, params.payload.payload);
    },
    onSuccess: (_, variables) => {
      isSubmittingRef.current = false;
      invalidateOperatingExceptions(queryClient, userSub, tenantId);
      setIsFormOpen(false);
      setEditingExceptionId(null);
      setFormValues(toExceptionFormValues());
      setFormError(null);
      setActionError(null);
      setActionSuccess(
        variables.mode === 'edit'
          ? 'Schedule exception updated.'
          : 'Schedule exception created.',
      );
    },
    onError: (error) => {
      isSubmittingRef.current = false;
      setActionSuccess(null);
      void handleOperatingMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to save schedule exception. Please try again.',
      ).then((message) => {
        setFormError(message);
      });
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (exceptionId: string) =>
      deleteOperatingScheduleException(tenantId, exceptionId),
    onSuccess: (_, deletedId) => {
      invalidateOperatingExceptions(queryClient, userSub, tenantId);
      setConfirmDeleteId(null);
      if (editingExceptionId === deletedId) {
        setIsFormOpen(false);
        setEditingExceptionId(null);
        setFormValues(toExceptionFormValues());
      }
      setActionError(null);
      setActionSuccess('Schedule exception deleted.');
    },
    onError: (error) => {
      setActionSuccess(null);
      void handleOperatingMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to delete schedule exception. Please try again.',
      ).then((message) => {
        setActionError(message);
      });
    },
  });

  function handleOpenCreateForm() {
    setEditingExceptionId(null);
    setFormValues(toExceptionFormValues());
    setFormError(null);
    setActionError(null);
    setActionSuccess(null);
    setConfirmDeleteId(null);
    setIsFormOpen(true);
  }

  function handleOpenEditForm(exception: OperatingScheduleException) {
    setEditingExceptionId(exception.id);
    setFormValues(toExceptionFormValues(exception));
    setFormError(null);
    setActionError(null);
    setActionSuccess(null);
    setConfirmDeleteId(null);
    setIsFormOpen(true);
  }

  function handleCancelForm() {
    setIsFormOpen(false);
    setEditingExceptionId(null);
    setFormValues(toExceptionFormValues());
    setFormError(null);
  }

  function handleExceptionTypeChange(nextType: OperatingExceptionType) {
    setFormError(null);
    setFormValues((current) => ({
      ...current,
      exceptionType: nextType,
      shifts:
        nextType === 'MODIFIED_HOURS'
          ? current.shifts.length > 0
            ? current.shifts
            : [createEmptyShift()]
          : [],
    }));
  }

  function handleAddExceptionShift() {
    setFormError(null);
    setFormValues((current) => {
      if (current.shifts.length >= MAX_SHIFTS_PER_DAY) {
        return current;
      }
      return {
        ...current,
        shifts: [...current.shifts, createEmptyShift()],
      };
    });
  }

  function handleRemoveExceptionShift(shiftIndex: number) {
    setFormError(null);
    setFormValues((current) => ({
      ...current,
      shifts: current.shifts.filter((_, index) => index !== shiftIndex),
    }));
  }

  function handleExceptionShiftChange(
    shiftIndex: number,
    field: keyof ShiftFormValue,
    value: string,
  ) {
    setFormError(null);
    setFormValues((current) => ({
      ...current,
      shifts: current.shifts.map((shift, index) =>
        index === shiftIndex ? { ...shift, [field]: value } : shift,
      ),
    }));
  }

  function handleSubmitException(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canEdit || saveMutation.isPending || isSubmittingRef.current) {
      return;
    }

    const validation = validateExceptionForm(formValues);
    if (!validation.valid) {
      setFormError(validation.error);
      return;
    }

    setFormError(null);
    setActionError(null);
    setActionSuccess(null);
    isSubmittingRef.current = true;
    saveMutation.mutate({
      mode: editingExceptionId ? 'edit' : 'create',
      exceptionId: editingExceptionId,
      payload: validation,
    });
  }

  const exceptions = exceptionsQuery.data ?? [];
  const hasFilters = Boolean(fromDate || toDate);

  return (
    <Card>
      <CardHeader>
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <CardTitle className="flex items-center gap-2 text-lg">
              <CalendarOff className="h-5 w-5 text-slate-600" />
              Schedule Exceptions
            </CardTitle>
            <CardDescription className="mt-1">
              Override regular weekly hours for public holidays, temporary closures, or special
              operating dates.
            </CardDescription>
          </div>
          {canEdit && !isFormOpen ? (
            <Button type="button" size="sm" onClick={handleOpenCreateForm}>
              <Plus className="mr-1.5 h-4 w-4" />
              Add exception
            </Button>
          ) : null}
        </div>
      </CardHeader>

      <CardContent className="space-y-5">
        <div className="flex flex-col gap-3 rounded-lg border border-slate-200 bg-slate-50/70 p-3 sm:flex-row sm:items-end">
          <div className="flex-1">
            <label
              htmlFor="exceptions-from-date"
              className="mb-1 block text-xs font-medium text-slate-700"
            >
              From date
            </label>
            <input
              id="exceptions-from-date"
              type="date"
              value={fromDate}
              onChange={(event) => setFromDate(event.target.value)}
              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            />
          </div>

          <div className="flex-1">
            <label
              htmlFor="exceptions-to-date"
              className="mb-1 block text-xs font-medium text-slate-700"
            >
              To date
            </label>
            <input
              id="exceptions-to-date"
              type="date"
              value={toDate}
              onChange={(event) => setToDate(event.target.value)}
              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            />
          </div>

          {hasFilters ? (
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() => {
                setFromDate('');
                setToDate('');
              }}
            >
              Reset filter
            </Button>
          ) : null}
        </div>

        {isDateRangeInvalid ? (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
            <span>Start date must not be after end date.</span>
          </div>
        ) : null}

        {actionError ? (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
            <span>{actionError}</span>
          </div>
        ) : null}

        {actionSuccess ? (
          <div
            role="status"
            className="flex items-start gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900"
          >
            <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
            <span>{actionSuccess}</span>
          </div>
        ) : null}

        {canEdit && isFormOpen ? (
          <form
            onSubmit={handleSubmitException}
            noValidate
            className="space-y-4 rounded-lg border border-slate-300 bg-slate-50/50 p-4"
          >
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-slate-900">
                {editingExceptionId ? 'Edit schedule exception' : 'New schedule exception'}
              </h3>
            </div>

            {formError ? (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                <span>{formError}</span>
              </div>
            ) : null}

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label
                  htmlFor="exception-date"
                  className="mb-1 block text-xs font-medium text-slate-700"
                >
                  Exception date
                </label>
                <input
                  id="exception-date"
                  type="date"
                  value={formValues.exceptionDate}
                  disabled={saveMutation.isPending}
                  onChange={(event) => {
                    setFormError(null);
                    setFormValues((current) => ({
                      ...current,
                      exceptionDate: event.target.value,
                    }));
                  }}
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                />
              </div>

              <div>
                <label
                  htmlFor="exception-type"
                  className="mb-1 block text-xs font-medium text-slate-700"
                >
                  Exception type
                </label>
                <select
                  id="exception-type"
                  value={formValues.exceptionType}
                  disabled={saveMutation.isPending}
                  onChange={(event) =>
                    handleExceptionTypeChange(event.target.value as OperatingExceptionType)
                  }
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  <option value="CLOSED">{EXCEPTION_TYPE_LABELS.CLOSED}</option>
                  <option value="MODIFIED_HOURS">{EXCEPTION_TYPE_LABELS.MODIFIED_HOURS}</option>
                </select>
              </div>
            </div>

            <div>
              <label
                htmlFor="exception-reason"
                className="mb-1 block text-xs font-medium text-slate-700"
              >
                Reason (optional)
              </label>
              <input
                id="exception-reason"
                type="text"
                maxLength={MAX_EXCEPTION_REASON_LENGTH}
                value={formValues.reason}
                disabled={saveMutation.isPending}
                placeholder="e.g. National Holiday, Inventory Day"
                onChange={(event) => {
                  setFormError(null);
                  setFormValues((current) => ({
                    ...current,
                    reason: event.target.value,
                  }));
                }}
                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              />
            </div>

            {formValues.exceptionType === 'MODIFIED_HOURS' ? (
              <div className="space-y-2.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold uppercase tracking-wide text-slate-600">
                    Special operating shifts
                  </span>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    disabled={
                      formValues.shifts.length >= MAX_SHIFTS_PER_DAY || saveMutation.isPending
                    }
                    onClick={handleAddExceptionShift}
                  >
                    <Plus className="mr-1.5 h-3.5 w-3.5" />
                    Add shift
                  </Button>
                </div>

                {formValues.shifts.map((shift, shiftIndex) => (
                  <div
                    key={`exception-shift-${shiftIndex}`}
                    className="grid grid-cols-1 gap-2 rounded-md border border-slate-200 bg-white p-3 sm:grid-cols-[1.4fr_1fr_1fr_auto] sm:items-end"
                  >
                    <div>
                      <label
                        htmlFor={`exception-shift-label-${shiftIndex}`}
                        className="mb-1 block text-xs font-medium text-slate-700"
                      >
                        Shift label (optional)
                      </label>
                      <input
                        id={`exception-shift-label-${shiftIndex}`}
                        type="text"
                        maxLength={MAX_SHIFT_LABEL_LENGTH}
                        value={shift.label}
                        disabled={saveMutation.isPending}
                        placeholder="e.g. Holiday hours"
                        onChange={(event) =>
                          handleExceptionShiftChange(shiftIndex, 'label', event.target.value)
                        }
                        className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                      />
                    </div>

                    <div>
                      <label
                        htmlFor={`exception-shift-open-${shiftIndex}`}
                        className="mb-1 block text-xs font-medium text-slate-700"
                      >
                        Opens at
                      </label>
                      <input
                        id={`exception-shift-open-${shiftIndex}`}
                        type="time"
                        value={shift.openTime}
                        disabled={saveMutation.isPending}
                        onChange={(event) =>
                          handleExceptionShiftChange(shiftIndex, 'openTime', event.target.value)
                        }
                        className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                      />
                    </div>

                    <div>
                      <label
                        htmlFor={`exception-shift-close-${shiftIndex}`}
                        className="mb-1 block text-xs font-medium text-slate-700"
                      >
                        Closes at
                      </label>
                      <input
                        id={`exception-shift-close-${shiftIndex}`}
                        type="time"
                        value={shift.closeTime}
                        disabled={saveMutation.isPending}
                        onChange={(event) =>
                          handleExceptionShiftChange(shiftIndex, 'closeTime', event.target.value)
                        }
                        className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                      />
                    </div>

                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      disabled={saveMutation.isPending}
                      aria-label={`Remove exception shift ${shiftIndex + 1}`}
                      onClick={() => handleRemoveExceptionShift(shiftIndex)}
                      className="text-slate-600 hover:text-red-700"
                    >
                      <Trash2 className="h-4 w-4 sm:mr-1" />
                      <span>Remove</span>
                    </Button>
                  </div>
                ))}
              </div>
            ) : null}

            <div className="flex flex-wrap items-center justify-end gap-2">
              <Button
                type="button"
                variant="outline"
                disabled={saveMutation.isPending}
                onClick={handleCancelForm}
              >
                Cancel
              </Button>
              <Button type="submit" disabled={saveMutation.isPending}>
                {saveMutation.isPending ? (
                  <>
                    <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                    Saving...
                  </>
                ) : editingExceptionId ? (
                  'Save changes'
                ) : (
                  'Create exception'
                )}
              </Button>
            </div>
          </form>
        ) : null}

        {isDateRangeInvalid ? null : exceptionsQuery.isLoading ? (
          <div className="flex items-center gap-2 py-6 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Loading schedule exceptions...</span>
          </div>
        ) : exceptionsQuery.isError ? (
          <div className="flex flex-col items-start gap-3 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900">
            <div className="flex items-start gap-2">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
              <span>
                {getErrorMessage(
                  exceptionsQuery.error,
                  'Unable to load schedule exceptions right now.',
                )}
              </span>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(
                  exceptionsQuery.error,
                  exceptionsQuery.refetch,
                  refreshUser,
                )
              }
            >
              <RefreshCw className="mr-2 h-3.5 w-3.5" />
              Retry
            </Button>
          </div>
        ) : exceptions.length === 0 ? (
          <div className="rounded-lg border border-dashed border-slate-300 px-4 py-8 text-center text-sm text-muted-foreground">
            {hasFilters
              ? 'No schedule exceptions match the selected date range.'
              : 'No schedule exceptions have been added yet.'}
          </div>
        ) : (
          <div className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white">
            {exceptions.map((exception) => {
              const isConfirmingDelete = confirmDeleteId === exception.id;
              return (
                <div
                  key={exception.id}
                  className="flex flex-col gap-3 px-4 py-3.5 sm:flex-row sm:items-start sm:justify-between"
                >
                  <div className="space-y-1.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-semibold text-slate-900">
                        {exception.exceptionDate}
                      </span>
                      <Badge
                        variant={exception.exceptionType === 'CLOSED' ? 'outline' : 'secondary'}
                      >
                        {EXCEPTION_TYPE_LABELS[exception.exceptionType]}
                      </Badge>
                    </div>

                    {exception.reason ? (
                      <p className="text-sm text-slate-600">{exception.reason}</p>
                    ) : null}

                    {exception.exceptionType === 'MODIFIED_HOURS' && exception.shifts.length > 0 ? (
                      <div className="flex flex-wrap items-center gap-2 pt-0.5">
                        {exception.shifts.map((shift, shiftIndex) => (
                          <span
                            key={`${exception.id}-shift-${shiftIndex}`}
                            className="rounded-md bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-800"
                          >
                            {shift.label ? `${shift.label}: ` : ''}
                            {formatTimeRangeDisplay(shift.openTime, shift.closeTime)}
                          </span>
                        ))}
                      </div>
                    ) : null}
                  </div>

                  {canEdit ? (
                    <div className="flex shrink-0 flex-wrap items-center gap-2">
                      {isConfirmingDelete ? (
                        <>
                          <Button
                            type="button"
                            variant="destructive"
                            size="sm"
                            disabled={deleteMutation.isPending}
                            onClick={() => deleteMutation.mutate(exception.id)}
                          >
                            {deleteMutation.isPending ? 'Deleting...' : 'Confirm delete'}
                          </Button>
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            disabled={deleteMutation.isPending}
                            onClick={() => setConfirmDeleteId(null)}
                          >
                            Cancel
                          </Button>
                        </>
                      ) : (
                        <>
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            onClick={() => handleOpenEditForm(exception)}
                          >
                            <Pencil className="mr-1.5 h-3.5 w-3.5" />
                            Edit
                          </Button>
                          <Button
                            type="button"
                            variant="ghost"
                            size="sm"
                            onClick={() => setConfirmDeleteId(exception.id)}
                            className="text-slate-600 hover:text-red-700"
                          >
                            <Trash2 className="mr-1.5 h-3.5 w-3.5" />
                            Delete
                          </Button>
                        </>
                      )}
                    </div>
                  ) : null}
                </div>
              );
            })}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
