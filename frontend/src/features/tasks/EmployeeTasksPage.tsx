import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Pencil, Plus, Settings2 } from 'lucide-react';
import { Link, Navigate, useParams, useSearchParams } from 'react-router-dom';
import { Button, buttonVariants } from '@/components/ui/button';
import { DayInput } from '@/components/ui/day-input';
import { shortDay, TABLE } from '@/components/ui/data-table';
import { SortableList, SortableRow } from '@/components/ui/sortable';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { assignStep, jobsQueryOptions, salesKeys } from '@/features/sales/sales-api';
import {
  changeTask,
  copyPreviousDay,
  createTask,
  deleteTask,
  employeeTasksQueryOptions,
  localToday,
  reorderTasks,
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

/** One employee's tasks on a day, and adding to them. */
export function EmployeeTasksPage() {
  const { membershipId = '' } = useParams<{ membershipId: string }>();
  return (
    <OwnerOnly allow="TASKS_ASSIGN">
      {(tenantId, userSub) => (
        <EmployeeView
          key={`${tenantId}-${membershipId}`}
          tenantId={tenantId}
          userSub={userSub}
          membershipId={membershipId}
        />
      )}
    </OwnerOnly>
  );
}

function EmployeeView({
  tenantId,
  userSub,
  membershipId,
}: {
  tenantId: string;
  userSub: string | undefined;
  membershipId: string;
}) {
  const queryClient = useQueryClient();
  const employees = useQuery(taskEmployeesQueryOptions(userSub, tenantId));
  const employee = employees.data?.find((person) => person.membershipId === membershipId);
  // The day is kept in the address, so a reload stays on it.
  const [params, setParams] = useSearchParams();
  const date = params.get('date') || localToday();
  const setDate = (value: string) => setParams(value ? { date: value } : {}, { replace: true });
  const day = useQuery({
    ...employeeTasksQueryOptions(userSub, tenantId, membershipId, date),
    enabled: Boolean(userSub) && date !== '',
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
  const reorder = useMutation({
    mutationFn: (ids: string[]) => reorderTasks(tenantId, membershipId, date, ids),
    onSettled: refresh,
  });
  const [editing, setEditing] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  // What the last addition did; a calling list may leave some numbers out.
  const [added, setAdded] = useState<string | null>(null);
  const tasks = day.data?.tasks ?? [];
  const edited = tasks.find((task) => task.id === editing);
  // Ones carried over from earlier days stay on top; only tasks of the chosen day change places.
  const carried = tasks.filter((task) => task.date !== date);
  const loaded = tasks.filter((task) => task.date === date);
  const ofDay = reorder.isPending
    ? reorder.variables.flatMap((id) => loaded.filter((task) => task.id === id))
    : loaded;
  const failed = change.error ?? copy.error ?? reorder.error ?? day.error ?? employees.error;
  const list = `/workspaces/${tenantId}/assign?date=${date}`;
  if (employees.data && !employee) {
    return <Navigate to={list} replace />;
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Link to={list} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to all employees
        </Link>
        <div className="flex flex-wrap items-center gap-2">
          <Link
            to={`/workspaces/${tenantId}/task-types`}
            className={buttonVariants({ variant: 'outline', size: 'sm' })}
          >
            <Settings2 className="h-4 w-4" aria-hidden="true" />
            Task types
          </Link>
          {/* Nothing can be given for a day that has gone. */}
          {!past && (
            <Button
              type="button"
              size="sm"
              onClick={() => {
                setAdded(null);
                setAdding(true);
              }}
            >
              <Plus className="h-4 w-4" aria-hidden="true" />
              Add task
            </Button>
          )}
        </div>
      </div>
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">
          {employee?.name ?? 'Tasks'}
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          A task shows to the employee on its day, as soon as you add it.
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <DayInput
          aria-label="Day"
          value={date}
          onChange={(day) => {
            setDate(day);
            setAdded(null);
            setMoved(null);
            copy.reset();
          }}
          className={INPUT}
        />
        <Button
          type="button"
          size="sm"
          variant="outline"
          disabled={past || copy.isPending}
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
      {Boolean(failed) && (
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
              setDate(moved.to);
              setMoved(null);
            }}
          >
            Show that day
          </button>
        </p>
      )}
      {added && (
        <p role="status" className="rounded-md bg-emerald-50 px-3 py-2 text-sm text-emerald-800">
          {added}
        </p>
      )}
      {day.data && tasks.length === 0 && (
        <p className="text-sm text-muted-foreground">Nothing for this day yet.</p>
      )}
      {tasks.length > 0 && (
        <SortableList ids={ofDay.map((task) => task.id)} onReorder={reorder.mutate}>
          <div className={TABLE.wrap}>
            <table className={TABLE.table}>
              <thead className={TABLE.head}>
                <tr>
                  <th scope="col" className={TABLE.th}>
                    <span className="sr-only">Order</span>
                  </th>
                  <th scope="col" className={TABLE.th}>
                    Sr no.
                  </th>
                  <th scope="col" className={TABLE.th}>
                    Task
                  </th>
                  <th scope="col" className={TABLE.th}>
                    <span className="sr-only">Edit</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {carried.map((task, index) => (
                  <tr key={task.id} className={TABLE.row}>
                    <td className={TABLE.td} />
                    <TaskCells task={task} number={index + 1} onEdit={setEditing} />
                  </tr>
                ))}
                {ofDay.map((task, index) => (
                  <SortableRow
                    key={task.id}
                    id={task.id}
                    name={task.title}
                    disabled={reorder.isPending}
                  >
                    <TaskCells
                      task={task}
                      number={carried.length + index + 1}
                      onEdit={setEditing}
                    />
                  </SortableRow>
                ))}
              </tbody>
            </table>
          </div>
        </SortableList>
      )}
      {adding && !past && (
        <AddTaskDialog
          tenantId={tenantId}
          userSub={userSub}
          membershipId={membershipId}
          date={date}
          onAdded={async (message) => {
            await refresh();
            setAdded(message);
            setAdding(false);
          }}
          onClose={() => setAdding(false)}
        />
      )}
      {edited && (
        <TaskDialog
          key={edited.id}
          tenantId={tenantId}
          task={edited}
          onChanged={refresh}
          onMoved={(to) => setMoved({ title: edited.title, to })}
          onClose={() => setEditing(null)}
        />
      )}
    </div>
  );
}

/** The serial number, the task itself and the button that edits it. */
function TaskCells({
  task,
  number,
  onEdit,
}: {
  task: Task;
  number: number;
  onEdit: (id: string) => void;
}) {
  return (
    <>
      <td className={`${TABLE.td} w-16 font-medium`}>{number}</td>
      <td className={TABLE.td}>
        <TaskSummary task={task} />
      </td>
      <td className={`${TABLE.td} w-24 text-right`}>
        <Button type="button" size="sm" variant="outline" onClick={() => onEdit(task.id)}>
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      </td>
    </>
  );
}

/** Changes, moves or deletes one task. A finished or cancelled one can only be deleted. */
function TaskDialog({
  tenantId,
  task,
  onChanged,
  onMoved,
  onClose,
}: {
  tenantId: string;
  task: Task;
  onChanged: () => Promise<unknown>;
  onMoved: (to: string) => void;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [title, setTitle] = useState(task.title);
  const [details, setDetails] = useState(task.details ?? '');
  const [values, setValues] = useState(task.fields.map((field) => field.value ?? ''));
  const [incentive, setIncentive] = useState(String(task.incentive ?? ''));
  const [to, setTo] = useState('');
  const open = task.status === 'PENDING';
  const general = task.kind === 'GENERAL';
  const action = useMutation({
    mutationFn: (run: () => Promise<unknown>) => run(),
    onSuccess: async () => {
      await onChanged();
      onClose();
    },
  });
  const ready =
    title.trim() !== '' &&
    task.fields.every((field, index) => !field.required || values[index]?.trim());

  // showModal keeps the focus inside and lets Escape close it.
  useEffect(() => {
    dialog.current?.showModal();
  }, []);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (open && ready && !action.isPending) {
      action.mutate(() =>
        changeTask(tenantId, task.id, {
          title: title.trim(),
          details: details.trim() || null,
          values,
          incentive: general && incentive ? Number(incentive) : null,
        }),
      );
    }
  }

  return (
    <dialog
      ref={dialog}
      onClose={onClose}
      aria-labelledby="task-dialog-title"
      className="m-auto max-h-[90vh] w-[calc(100%-2rem)] max-w-lg overflow-y-auto rounded-xl border bg-background p-6 shadow-lg backdrop:bg-black/40"
    >
      <div className="space-y-4">
        <h2 id="task-dialog-title" className="text-lg font-semibold">
          {open ? 'Edit task' : task.title}
        </h2>
        <form onSubmit={handleSubmit} className="space-y-3">
          {open ? (
            <>
              <label className="block space-y-1 text-sm font-medium">
                Title
                <input
                  maxLength={100}
                  value={title}
                  onChange={(event) => setTitle(event.target.value)}
                  className={`${INPUT} w-full font-normal`}
                />
              </label>
              {task.fields.map((field, index) => (
                <label key={field.label} className="block space-y-1 text-sm font-medium">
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
                    className={`${INPUT} w-full font-normal`}
                  />
                </label>
              ))}
              {general && (
                <label className="block space-y-1 text-sm font-medium">
                  Incentive, ₹ (optional)
                  <input
                    type="number"
                    min="1"
                    step="0.01"
                    value={incentive}
                    onChange={(event) => setIncentive(event.target.value)}
                    className={`${INPUT} w-full font-normal`}
                  />
                </label>
              )}
              <label className="block space-y-1 text-sm font-medium">
                Details (optional)
                <textarea
                  rows={3}
                  maxLength={2000}
                  value={details}
                  onChange={(event) => setDetails(event.target.value)}
                  className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm font-normal"
                />
              </label>
            </>
          ) : (
            <p className="text-sm text-muted-foreground">
              This task is {task.status === 'DONE' ? 'done' : 'cancelled'}, so it can only be
              deleted.
            </p>
          )}
          {action.error && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(action.error, 'Unable to change this task.')}
            </p>
          )}
          <div className="flex justify-end gap-2">
            <Button type="button" size="sm" variant="outline" onClick={onClose}>
              Cancel
            </Button>
            {open && (
              <Button type="submit" size="sm" disabled={!ready || action.isPending}>
                Save
              </Button>
            )}
          </div>
        </form>
        <div className="space-y-3 border-t pt-4">
          {open && general && (
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-sm font-medium">Move to</span>
              <DayInput
                aria-label="New day"
                min={localToday()}
                value={to}
                onChange={setTo}
                className={INPUT}
              />
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={action.isPending || to < localToday() || to === task.date}
                onClick={() =>
                  action.mutate(async () => {
                    await rescheduleTask(tenantId, task.id, to);
                    onMoved(to);
                  })
                }
              >
                Move
              </Button>
            </div>
          )}
          <Button
            type="button"
            size="sm"
            variant="outline"
            className="text-destructive"
            disabled={action.isPending}
            onClick={() => {
              if (window.confirm(`Delete "${task.title}"? Its history is deleted too.`)) {
                action.mutate(() => deleteTask(tenantId, task.id));
              }
            }}
          >
            Delete task
          </Button>
        </div>
      </div>
    </dialog>
  );
}

const ONE_OFF = { general: 'one-off-general', calling: 'one-off-calling' };

function AddTaskDialog({
  tenantId,
  userSub,
  membershipId,
  date,
  onAdded,
  onClose,
}: {
  tenantId: string;
  userSub: string | undefined;
  membershipId: string;
  date: string;
  onAdded: (message: string) => Promise<unknown>;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  // showModal keeps the focus inside and lets Escape close it.
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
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
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) });
      await onAdded('Work given.');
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
    onSuccess: ({ added, skipped }) =>
      onAdded(
        'Task added' +
          (added > 0 ? ` with ${added} numbers` : '') +
          (skipped > 0 ? `; ${skipped} left out (invalid, closed or repeated)` : '') +
          '.',
      ),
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
    <dialog
      ref={dialog}
      onClose={onClose}
      aria-labelledby="add-task-title"
      className="m-auto max-h-[90vh] w-[calc(100%-2rem)] max-w-lg overflow-y-auto rounded-xl border bg-background p-6 shadow-lg backdrop:bg-black/40"
    >
      <form onSubmit={handleSubmit} className="space-y-3">
        <h2 id="add-task-title" className="text-lg font-semibold">
          Add task
        </h2>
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
        <div className="flex justify-end gap-2">
          <Button type="button" size="sm" variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button
            type="submit"
            size="sm"
            disabled={work ? give.isPending : !ready || add.isPending}
          >
            {work ? 'Give this work' : add.isPending ? 'Adding...' : 'Add'}
          </Button>
        </div>
      </form>
    </dialog>
  );
}
