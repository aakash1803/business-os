import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowDown, ArrowUp } from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { shortDay } from '@/components/ui/data-table';
import { DayInput } from '@/components/ui/day-input';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { assignStep, jobsQueryOptions, salesKeys } from '@/features/sales/sales-api';
import {
  cancelTask,
  copyPreviousDay,
  createTask,
  employeeTasksQueryOptions,
  localToday,
  moveTask,
  rescheduleTask,
  taskEmployeesQueryOptions,
  taskKeys,
  templatesQueryOptions,
  type Task,
  type TaskTemplate,
} from '@/features/tasks/task-api';
import { TaskSummary } from '@/features/tasks/TaskSummary';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

export function AssignPage() {
  return (
    <OwnerOnly allow="TASKS_ASSIGN">
      {(tenantId, userSub) => <AssignView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function AssignView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const employees = useQuery(taskEmployeesQueryOptions(userSub, tenantId));
  // The employee and day are kept in the address, so a reload stays on them.
  const [params, setParams] = useSearchParams();
  const chosen = params.get('employee') ?? '';
  const date = params.get('date') || localToday();
  const show = (name: 'employee' | 'date', value: string) =>
    setParams(
      (current) => {
        const next = new URLSearchParams(current);
        if (value) next.set(name, value);
        else next.delete(name);
        return next;
      },
      { replace: true },
    );
  const membershipId = chosen || employees.data?.[0]?.membershipId || '';
  const day = useQuery({
    ...employeeTasksQueryOptions(userSub, tenantId, membershipId, date),
    enabled: Boolean(userSub) && membershipId !== '' && date !== '',
  });
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: taskKeys.all(userSub, tenantId) });
  const change = useMutation({
    mutationFn: (action: () => Promise<unknown>) => action(),
    onSettled: refresh,
  });
  const copy = useMutation({
    mutationFn: () => copyPreviousDay(tenantId, membershipId, date),
    onSettled: refresh,
  });
  const past = date < localToday();
  // A moved task leaves this day's list, so say where it went.
  const [moved, setMoved] = useState<{ title: string; to: string } | null>(null);
  // Only tasks of the chosen day can change places.
  const ofDay = day.data?.tasks.filter((task) => task.date === date) ?? [];
  const failed = change.error ?? copy.error ?? day.error ?? employees.error;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Assign tasks</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            A task shows to the employee on its day, as soon as you add it.
          </p>
        </div>
        <Link
          to={`/workspaces/${tenantId}/task-types`}
          className="text-sm font-medium text-primary underline underline-offset-4"
        >
          Task types
        </Link>
      </div>
      {employees.data?.length === 0 ? (
        <p className="text-sm text-muted-foreground">Invite an employee first.</p>
      ) : (
        <>
          <div className="flex flex-wrap items-center gap-3">
            <select
              aria-label="Employee"
              value={membershipId}
              onChange={(event) => {
                show('employee', event.target.value);
                setMoved(null);
                copy.reset();
              }}
              className={INPUT}
            >
              {employees.data?.map((person) => (
                <option key={person.membershipId} value={person.membershipId}>
                  {person.name}
                </option>
              ))}
            </select>
            <DayInput
              aria-label="Day"
              value={date}
              onChange={(day) => {
                show('date', day);
                setMoved(null);
                copy.reset();
              }}
              className={INPUT}
            />
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={past || !membershipId || copy.isPending}
              onClick={() => copy.mutate()}
            >
              Copy previous day
            </Button>
            {copy.data && (
              <span role="status" className="text-sm">
                {copy.data.copied} copied. Calling tasks need numbers, so add those yourself.
              </span>
            )}
          </div>
          {failed && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(failed, 'Unable to change the tasks.')}
            </p>
          )}
          {moved && (
            <p role="status" className="rounded-md bg-emerald-50 px-3 py-2 text-sm text-emerald-800">
              “{moved.title}” moved to {shortDay(moved.to)}.{' '}
              <button
                type="button"
                className="font-medium underline underline-offset-4"
                onClick={() => {
                  show('date', moved.to);
                  setMoved(null);
                }}
              >
                Show that day
              </button>
            </p>
          )}
          <div className="grid items-start gap-4 xl:grid-cols-[2fr_1fr]">
            <ul className="space-y-3">
              {day.data?.tasks.length === 0 && (
                <li className="text-sm text-muted-foreground">Nothing for this day yet.</li>
              )}
              {day.data?.tasks.map((task, index) => (
                <li key={task.id}>
                  <TaskSummary task={task} number={index + 1}>
                    {task.status === 'PENDING' && (
                      <Manage
                        tenantId={tenantId}
                        task={task}
                        first={ofDay[0]?.id === task.id || task.date !== date}
                        last={ofDay.at(-1)?.id === task.id || task.date !== date}
                        busy={change.isPending}
                        run={change.mutate}
                        onMoved={(to) => setMoved({ title: task.title, to })}
                      />
                    )}
                  </TaskSummary>
                </li>
              ))}
            </ul>
            {!past && membershipId && (
              <AddTask
                key={`${membershipId}-${date}`}
                tenantId={tenantId}
                userSub={userSub}
                membershipId={membershipId}
                date={date}
                onAdded={refresh}
              />
            )}
          </div>
        </>
      )}
    </div>
  );
}

function Manage({
  tenantId,
  task,
  first,
  last,
  busy,
  run,
  onMoved,
}: {
  tenantId: string;
  task: Task;
  first: boolean;
  last: boolean;
  busy: boolean;
  run: (action: () => Promise<unknown>) => void;
  onMoved: (to: string) => void;
}) {
  // Null until "Move" is pressed.
  const [to, setTo] = useState<string | null>(null);
  return (
    <div className="flex flex-wrap items-center gap-2">
      <Button
        type="button"
        size="icon"
        variant="ghost"
        aria-label={`Move ${task.title} up`}
        disabled={first || busy}
        onClick={() => run(() => moveTask(tenantId, task.id, true))}
      >
        <ArrowUp className="h-4 w-4" aria-hidden="true" />
      </Button>
      <Button
        type="button"
        size="icon"
        variant="ghost"
        aria-label={`Move ${task.title} down`}
        disabled={last || busy}
        onClick={() => run(() => moveTask(tenantId, task.id, false))}
      >
        <ArrowDown className="h-4 w-4" aria-hidden="true" />
      </Button>
      {task.kind === 'GENERAL' &&
        (to === null ? (
          <Button type="button" size="sm" variant="outline" disabled={busy} onClick={() => setTo('')}>
            Move
          </Button>
        ) : (
          <span className="flex items-center gap-2">
            <DayInput
              aria-label={`New day for ${task.title}`}
              min={localToday()}
              value={to}
              onChange={setTo}
              className={INPUT}
            />
            <Button
              type="button"
              size="sm"
              disabled={busy || to < localToday() || to === task.date}
              onClick={() =>
                run(async () => {
                  await rescheduleTask(tenantId, task.id, to);
                  onMoved(to);
                })
              }
            >
              Save
            </Button>
            <Button type="button" size="sm" variant="ghost" onClick={() => setTo(null)}>
              Close
            </Button>
          </span>
        ))}
      <Button
        type="button"
        size="sm"
        variant="outline"
        disabled={busy}
        onClick={() => {
          if (window.confirm(`Cancel "${task.title}"?`)) {
            run(() => cancelTask(tenantId, task.id));
          }
        }}
      >
        Cancel task
      </Button>
    </div>
  );
}

const ONE_OFF = { general: 'one-off-general', calling: 'one-off-calling' };

function AddTask({
  tenantId,
  userSub,
  membershipId,
  date,
  onAdded,
}: {
  tenantId: string;
  userSub: string | undefined;
  membershipId: string;
  date: string;
  onAdded: () => unknown;
}) {
  const templates = useQuery(templatesQueryOptions(userSub, tenantId)).data ?? [];
  const [type, setType] = useState(ONE_OFF.general);
  const [title, setTitle] = useState('');
  const [details, setDetails] = useState('');
  const [values, setValues] = useState<string[]>([]);
  const [fromPool, setFromPool] = useState('');
  const [numbers, setNumbers] = useState('');
  const [incentive, setIncentive] = useState('');
  const template: TaskTemplate | undefined = templates.find((item) => item.id === type);
  // Delivery steps of confirmed sales that nobody has yet.
  const waiting = (useQuery(jobsQueryOptions(userSub, tenantId)).data ?? []).flatMap((job) =>
    job.steps
      .filter((step) => step.state === 'WAITING')
      .map((step) => ({ id: step.id, label: `${step.title} - ${job.title} (${job.phone})` })),
  );
  const work = waiting.find((step) => step.id === type);
  const queryClient = useQueryClient();
  const give = useMutation({
    mutationFn: (stepId: string) => assignStep(tenantId, stepId, membershipId, date),
    onSuccess: () => {
      setType(ONE_OFF.general);
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) }),
        onAdded(),
      ]);
    },
  });
  const calling = template ? template.kind === 'LEAD_CALLING' : type === ONE_OFF.calling;
  const add = useMutation({
    mutationFn: () =>
      createTask(tenantId, {
        membershipId,
        date,
        templateId: template?.id ?? null,
        kind: template ? null : calling ? 'LEAD_CALLING' : 'GENERAL',
        title: template ? null : title.trim(),
        details: details.trim() || null,
        values: template?.fields.map((_, index) => values[index] ?? '') ?? [],
        fromPool: calling ? Number(fromPool) || 0 : 0,
        numbers: calling ? numbers.trim() || null : null,
        incentive: !template && !calling && incentive ? Number(incentive) : null,
      }),
    onSuccess: () => {
      setTitle('');
      setDetails('');
      setValues([]);
      setFromPool('');
      setNumbers('');
      setIncentive('');
      return onAdded();
    },
  });
  const ready =
    (template !== undefined || title.trim() !== '') &&
    (!calling || Number(fromPool) > 0 || numbers.trim() !== '') &&
    (template?.fields.every((field, index) => !field.required || values[index]?.trim()) ?? true);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (work) {
      if (!give.isPending) {
        give.mutate(work.id);
      }
    } else if (ready && !add.isPending) {
      add.mutate();
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Add a task</CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={handleSubmit} className="space-y-3">
          <select
            aria-label="Task type"
            value={type}
            onChange={(event) => {
              setType(event.target.value);
              setValues([]);
              add.reset();
            }}
            className={`${INPUT} w-full`}
          >
            <option value={ONE_OFF.general}>One-off task</option>
            <option value={ONE_OFF.calling}>One-off calling list</option>
            {templates.map((item) => (
              <option key={item.id} value={item.id}>
                {item.title}
              </option>
            ))}
            {waiting.length > 0 && (
              <optgroup label="Waiting work from sales">
                {waiting.map((step) => (
                  <option key={step.id} value={step.id}>
                    {step.label}
                  </option>
                ))}
              </optgroup>
            )}
          </select>
          {give.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(give.error, 'Unable to give out this work.')}
            </p>
          )}
          {!template && !work && (
            <input
              aria-label="Title"
              placeholder="Title"
              maxLength={100}
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              className={`${INPUT} w-full`}
            />
          )}
          {template?.fields.map((field, index) => (
            <label key={field.label} className="block space-y-1 text-sm">
              {field.label}
              {field.required ? '' : ' (optional)'}
              <input
                type={
                  { TEXT: 'text', NUMBER: 'number', DATE: 'date', LINK: 'url' }[field.kind]
                }
                step="any"
                maxLength={500}
                value={values[index] ?? ''}
                onChange={(event) => {
                  const next = [...values];
                  next[index] = event.target.value;
                  setValues(next);
                }}
                className={`${INPUT} w-full`}
              />
            </label>
          ))}
          {calling && (
            <>
              <label className="block space-y-1 text-sm">
                Leads to take from the pool
                <input
                  type="number"
                  min="0"
                  max="500"
                  value={fromPool}
                  onChange={(event) => setFromPool(event.target.value)}
                  className={`${INPUT} w-full`}
                />
              </label>
              <label className="block space-y-1 text-sm">
                Or paste numbers, one per line
                <textarea
                  rows={4}
                  value={numbers}
                  onChange={(event) => setNumbers(event.target.value)}
                  className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm"
                />
              </label>
            </>
          )}
          {!template && !work && !calling && (
            <label className="block space-y-1 text-sm">
              Incentive, ₹ (optional)
              <input
                type="number"
                min="1"
                step="0.01"
                value={incentive}
                onChange={(event) => setIncentive(event.target.value)}
                className={`${INPUT} w-full`}
              />
            </label>
          )}
          {!work && <textarea
            aria-label="Details"
            placeholder="Details (optional)"
            rows={3}
            maxLength={2000}
            value={details}
            onChange={(event) => setDetails(event.target.value)}
            className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm"
          />}
          {add.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(add.error, 'Unable to add this task.')}
            </p>
          )}
          {add.isSuccess && (
            <p role="status" className="text-sm text-emerald-700">
              Added
              {add.data.added > 0 && ` with ${add.data.added} numbers`}
              {add.data.skipped > 0 && `; ${add.data.skipped} left out (invalid, closed or repeated)`}
              .
            </p>
          )}
          <Button type="submit" disabled={work ? give.isPending : !ready || add.isPending}>
            {work ? 'Give this work' : add.isPending ? 'Adding...' : 'Add task'}
          </Button>
        </form>
      </CardContent>
    </Card>
  );
}
