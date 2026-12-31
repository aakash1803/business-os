import type { ReactNode } from 'react';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent } from '@/components/ui/card';
import { ProgressBar } from '@/features/leads/ProgressBar';
import type { Task } from '@/features/tasks/task-api';

const HISTORY: Record<string, string> = {
  ASSIGNED: 'Assigned',
  EDITED: 'Edited',
  NOTE: 'Note',
  ACTION: 'Action',
  DONE: 'Done',
  REOPENED: 'Reopened',
  MOVED: 'Moved to',
  CANCELLED: 'Cancelled',
};

/** A task as both the person giving it and the person doing it see it. */
export function TaskSummary({
  task,
  number,
  children,
}: {
  task: Task;
  /** Its place in the day's list. */
  number?: number;
  children?: ReactNode;
}) {
  return (
    <Card className={task.status === 'CANCELLED' ? 'opacity-60' : undefined}>
      <CardContent className="space-y-3 pt-6">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="text-base font-semibold">
            {number != null && `${number}. `}
            {task.title}
          </h3>
          {task.status === 'DONE' && <Badge className="bg-green-100 text-green-800">Done</Badge>}
          {task.status === 'CANCELLED' && <Badge variant="outline">Cancelled</Badge>}
          {task.overdue && (
            <Badge className="bg-amber-100 text-amber-900">Overdue since {task.date}</Badge>
          )}
        </div>
        {task.incentive != null && (
          <p className="text-sm text-muted-foreground">
            Incentive ₹{task.incentive}
            {task.incentiveState === 'APPROVED' && ' · approved'}
            {task.incentiveState === 'DECLINED' && ' · not approved'}
            {!task.incentiveState && ' · counts once done and approved'}
          </p>
        )}
        {task.details && <p className="whitespace-pre-wrap text-sm">{task.details}</p>}
        {task.fields.some((field) => field.value) && (
          <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-1 text-sm">
            {task.fields
              .filter((field) => field.value)
              .map((field) => (
                <div key={field.label} className="contents">
                  <dt className="text-muted-foreground">{field.label}</dt>
                  <dd className="break-all">
                    {field.kind === 'LINK' ? (
                      <a
                        href={field.value!}
                        target="_blank"
                        rel="noreferrer"
                        className="text-primary underline underline-offset-4"
                      >
                        {field.value}
                      </a>
                    ) : (
                      field.value
                    )}
                  </dd>
                </div>
              ))}
          </dl>
        )}
        {task.kind === 'LEAD_CALLING' && (
          <div className="space-y-1">
            <p className="text-sm text-muted-foreground">
              {task.done} of {task.total} numbers have a result
            </p>
            <ProgressBar done={task.done} total={task.total} />
          </div>
        )}
        {children}
        {task.history.length > 0 && (
          <details>
            <summary className="cursor-pointer text-xs text-muted-foreground">
              History ({task.history.length})
            </summary>
            <ul className="mt-2 space-y-1 text-xs">
              {task.history.map((event, index) => (
                <li key={`${event.at}-${index}`} className="whitespace-pre-wrap">
                  <span className="font-medium">{HISTORY[event.type] ?? event.type}</span>
                  {event.text && `: ${event.text}`}
                  <span className="text-muted-foreground">
                    {' '}
                    ·{' '}
                    {new Date(event.at).toLocaleString('en-IN', {
                      dateStyle: 'medium',
                      timeStyle: 'short',
                    })}
                    {event.by && ` · ${event.by}`}
                  </span>
                </li>
              ))}
            </ul>
          </details>
        )}
      </CardContent>
    </Card>
  );
}
