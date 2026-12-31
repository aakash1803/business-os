import { useQueries, useQuery } from '@tanstack/react-query';
import { CircleCheck, CircleDashed } from 'lucide-react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { buttonVariants } from '@/components/ui/button';
import { TABLE } from '@/components/ui/data-table';
import { DayInput } from '@/components/ui/day-input';
import { dailyAttendanceQueryOptions } from '@/features/attendance/attendance-api';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import {
  employeeTasksQueryOptions,
  localToday,
  taskEmployeesQueryOptions,
} from '@/features/tasks/task-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

type Presence = 'IN' | 'OUT' | 'ABSENT';

const PRESENCE: Record<Presence, { dot: string; label: string }> = {
  IN: { dot: 'bg-emerald-500', label: 'Checked in' },
  OUT: { dot: 'bg-red-500', label: 'Checked out' },
  ABSENT: { dot: 'bg-slate-300', label: 'Not checked in' },
};

/** Every employee on a day: whether they are in, and what they have been given. */
export function AssignPage() {
  const { tenantId: id } = useParams<{ tenantId: string }>();
  return (
    <OwnerOnly allow="TASKS_ASSIGN">
      {(tenantId, userSub) => (
        <TenantWorkspaceBoundary
          tenantId={id}
          loadingMessage="Loading tasks..."
          errorTitle="Unable to load tasks"
        >
          {(context) => (
            <TeamView
              key={tenantId}
              tenantId={tenantId}
              userSub={userSub}
              // Only the owner may read the team's attendance.
              owner={context.role === 'OWNER'}
            />
          )}
        </TenantWorkspaceBoundary>
      )}
    </OwnerOnly>
  );
}

function TeamView({
  tenantId,
  userSub,
  owner,
}: {
  tenantId: string;
  userSub: string | undefined;
  owner: boolean;
}) {
  const [params, setParams] = useSearchParams();
  const date = params.get('date') || localToday();
  const employees = useQuery(taskEmployeesQueryOptions(userSub, tenantId));
  const attendance = useQuery({
    ...dailyAttendanceQueryOptions(userSub, tenantId, date),
    // There is no attendance for a day still to come.
    enabled: Boolean(userSub) && owner && date <= localToday(),
    refetchInterval: 60_000,
  });
  const days = useQueries({
    queries: (employees.data ?? []).map((person) =>
      employeeTasksQueryOptions(userSub, tenantId, person.membershipId, date),
    ),
  });
  const failed = employees.error ?? attendance.error ?? days.find((day) => day.error)?.error;

  function presence(membershipId: string): Presence | null {
    const entry = attendance.data?.entries.find((item) => item.membershipId === membershipId);
    if (!entry) {
      return null;
    }
    const latest = entry.sessions.at(-1);
    return !latest ? 'ABSENT' : latest.checkOutAt ? 'OUT' : 'IN';
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Assign tasks</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Open an employee to see and add their tasks for the day.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <DayInput
            aria-label="Day"
            value={date}
            onChange={(day) => setParams(day ? { date: day } : {}, { replace: true })}
            className={INPUT}
          />
        </div>
      </div>
      {failed && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to load the tasks.')}
        </p>
      )}
      {!employees.data ? (
        !employees.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading employees...
          </p>
        )
      ) : employees.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">Invite an employee first.</p>
      ) : (
        <div className={TABLE.wrap}>
          <table className={TABLE.table}>
            <thead className={TABLE.head}>
              <tr>
                <th scope="col" className={TABLE.th}>
                  Employee
                </th>
                <th scope="col" className={`${TABLE.th} text-center`}>
                  Check-in
                </th>
                <th scope="col" className={`${TABLE.th} text-center`}>
                  Assigned
                </th>
                <th scope="col" className={`${TABLE.th} text-center`}>
                  Tasks
                </th>
                <th scope="col" className={TABLE.th}>
                  <span className="sr-only">Open</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {employees.data.map((person, index) => {
                const here = presence(person.membershipId);
                // Cancelled ones and those carried over from earlier days are not counted.
                const count = days[index]?.data?.tasks.filter(
                  (task) => task.date === date && task.status !== 'CANCELLED',
                ).length;
                return (
                  <tr key={person.membershipId} className={TABLE.row}>
                    <th scope="row" className={`${TABLE.td} font-medium`}>
                      {person.name}
                    </th>
                    <td className={`${TABLE.td} text-center`}>
                      {here ? (
                        <span title={PRESENCE[here].label}>
                          <span
                            aria-hidden="true"
                            className={`inline-block h-3 w-3 rounded-full ${PRESENCE[here].dot}`}
                          />
                          <span className="sr-only">{PRESENCE[here].label}</span>
                        </span>
                      ) : (
                        <span className="text-muted-foreground">—</span>
                      )}
                    </td>
                    <td className={`${TABLE.td} text-center`}>
                      {count === undefined ? (
                        <span className="text-muted-foreground">—</span>
                      ) : count > 0 ? (
                        <CircleCheck
                          className="inline h-5 w-5 text-emerald-600"
                          aria-label="Assigned"
                        />
                      ) : (
                        <CircleDashed
                          className="inline h-5 w-5 text-slate-400"
                          aria-label="Not assigned"
                        />
                      )}
                    </td>
                    <td className={`${TABLE.td} text-center`}>{count ?? '—'}</td>
                    <td className={`${TABLE.td} text-right`}>
                      <Link
                        to={`/workspaces/${tenantId}/assign/${person.membershipId}?date=${date}`}
                        className={buttonVariants({ variant: 'outline', size: 'sm' })}
                      >
                        Open
                      </Link>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
