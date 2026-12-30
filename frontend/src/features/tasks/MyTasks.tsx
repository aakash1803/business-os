import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button, buttonVariants } from '@/components/ui/button';
import { myPayLinkQueryOptions, payLink } from '@/features/paypage/paypage-api';
import {
  addTaskNote,
  localToday,
  logTaskAction,
  myTasksQueryOptions,
  planMessageUrl,
  setTaskDone,
  taskKeys,
  type Task,
} from '@/features/tasks/task-api';
import { TaskSummary } from '@/features/tasks/TaskSummary';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

/** The employee's tasks for today, or for an earlier day. */
export function MyTasks({
  tenantId,
  userSub,
  date,
  onDate,
}: {
  tenantId: string;
  userSub: string | undefined;
  /** '' for today. */
  date: string;
  onDate: (date: string) => void;
}) {
  const queryClient = useQueryClient();
  const query = useQuery(myTasksQueryOptions(userSub, tenantId, date));
  const link = useQuery(myPayLinkQueryOptions(userSub, tenantId)).data?.token;
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: taskKeys.all(userSub, tenantId) }),
  });

  return (
    <section className="space-y-3" aria-label="Tasks">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">Tasks</h2>
        <label className="flex items-center gap-2 text-sm">
          Day
          <input
            type="date"
            max={localToday()}
            value={date || localToday()}
            onChange={(event) =>
              onDate(event.target.value === localToday() ? '' : event.target.value)
            }
            className={INPUT}
          />
        </label>
      </div>
      {(query.isError || change.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(change.error ?? query.error, 'Unable to load your tasks.')}
        </p>
      )}
      {query.data?.tasks.length === 0 && (
        <p className="text-sm text-muted-foreground">No tasks were given for this day.</p>
      )}
      <ul className="grid gap-3 xl:grid-cols-2">
        {query.data?.tasks.map((task, index) => (
          <li key={task.id}>
            <TaskSummary task={task} number={index + 1}>
              {task.status !== 'CANCELLED' && (
                <Controls
                  tenantId={tenantId}
                  task={task}
                  link={link ? payLink(link) : null}
                  busy={change.isPending}
                  run={change.mutate}
                />
              )}
            </TaskSummary>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Controls({
  tenantId,
  task,
  link,
  busy,
  run,
}: {
  tenantId: string;
  task: Task;
  link: string | null;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}) {
  const [note, setNote] = useState('');

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (note.trim() && !busy) {
      run(() => addTaskNote(tenantId, task.id, note.trim()).then(() => setNote('')));
    }
  }

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap gap-2">
        {task.kind === 'GENERAL' && (
          <Button
            type="button"
            size="sm"
            variant={task.status === 'DONE' ? 'outline' : 'default'}
            disabled={busy}
            onClick={() => run(() => setTaskDone(tenantId, task.id, task.status !== 'DONE'))}
          >
            {task.status === 'DONE' ? 'Not done after all' : 'Mark done'}
          </Button>
        )}
        {/* A calling task's actions sit beside each number in the list below. */}
        {task.kind === 'GENERAL' &&
          task.actions.map((action) =>
            action.behaviour === 'SEND_PLAN' && link ? (
              <a
                key={action.name}
                href={planMessageUrl(link)}
                target="_blank"
                rel="noreferrer"
                className={buttonVariants({ size: 'sm', variant: 'outline' })}
                onClick={() => run(() => logTaskAction(tenantId, task.id, action.name))}
              >
                {action.name}
              </a>
            ) : (
              <Button
                key={action.name}
                type="button"
                size="sm"
                variant="outline"
                disabled={busy || action.behaviour === 'SEND_PLAN'}
                title={action.behaviour === 'SEND_PLAN' ? 'You have no pay link yet' : undefined}
                onClick={() => run(() => logTaskAction(tenantId, task.id, action.name))}
              >
                {action.name}
              </Button>
            ),
          )}
      </div>
      <form onSubmit={handleSubmit} className="flex gap-2">
        <input
          aria-label={`Note on ${task.title}`}
          placeholder="Add a note"
          maxLength={2000}
          value={note}
          onChange={(event) => setNote(event.target.value)}
          className={`${INPUT} min-w-0 flex-1`}
        />
        <Button type="submit" size="sm" variant="outline" disabled={!note.trim() || busy}>
          Add
        </Button>
      </form>
    </div>
  );
}
