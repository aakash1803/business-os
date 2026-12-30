import { Check, Circle } from 'lucide-react';
import { ProgressBar } from '@/features/leads/ProgressBar';
import type { MemberDay } from '@/features/tasks/task-api';

/** How much of the day's work is finished, opening to each task. */
export function DayTasks({ tasks }: { tasks: MemberDay['tasks'] }) {
  if (tasks.length === 0) {
    return <p className="text-sm text-muted-foreground">No tasks for this day.</p>;
  }
  const done = tasks.filter((task) => task.status === 'DONE').length;
  return (
    <div className="space-y-1.5">
      <p className="text-sm">
        <span className="font-semibold">
          Tasks {done} of {tasks.length}
        </span>{' '}
        done
      </p>
      <ProgressBar done={done} total={tasks.length} />
      <details className="text-sm">
        <summary className="cursor-pointer text-muted-foreground">Show tasks</summary>
        <ul className="mt-2 space-y-1.5">
          {tasks.map((task) => (
            <li key={task.id} className="flex items-start gap-2">
              {task.status === 'DONE' ? (
                <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" aria-label="Done" />
              ) : (
                <Circle
                  className="mt-0.5 h-4 w-4 shrink-0 text-slate-400"
                  aria-label="Not done"
                />
              )}
              <span>
                {task.title}
                {task.kind === 'LEAD_CALLING' && task.total > 0 && (
                  <span className="text-muted-foreground">
                    {' '}
                    ({task.done} of {task.total} numbers)
                  </span>
                )}
                {task.overdue && <span className="text-amber-700"> · from an earlier day</span>}
              </span>
            </li>
          ))}
        </ul>
      </details>
    </div>
  );
}
