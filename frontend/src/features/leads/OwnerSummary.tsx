import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Gauge } from '@/features/dashboard/charts';
import { teamProgressQueryOptions, type TeamProgress } from '@/features/leads/progress-api';
import { ProgressBar } from '@/features/leads/ProgressBar';
import { getErrorMessage } from '@/lib/errors';

const REFRESH_MS = 30_000;

/** The team's day at a glance. */
export function OwnerSummary({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const query = useQuery({
    ...teamProgressQueryOptions(userSub, tenantId, ''),
    refetchInterval: REFRESH_MS,
  });
  const employees = query.data?.employees ?? [];
  const total = (value: (row: TeamProgress['employees'][number]) => number) =>
    employees.reduce((sum, row) => sum + value(row), 0);
  const notIn = employees.filter((row) => row.checkInAt === null).map((row) => row.name);
  const done = total((row) => row.done);
  const assigned = total((row) => row.assigned);

  return (
    <Card>
      <CardHeader className="flex-row items-center justify-between space-y-0 p-5 pb-3">
        <CardTitle className="text-base">Team today</CardTitle>
        <Link
          to={`/workspaces/${tenantId}/progress`}
          className="text-xs font-medium text-primary underline-offset-4 hover:underline"
        >
          See team progress
        </Link>
      </CardHeader>
      <CardContent className="space-y-4 p-5 pt-0">
        {query.isError && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(query.error, "Unable to load today's numbers.")}
          </p>
        )}
        {query.data && employees.length === 0 && (
          <p className="text-sm text-muted-foreground">No employees yet.</p>
        )}
        {employees.length > 0 && (
          <>
            <Gauge done={done} total={assigned} label={`${done} of ${assigned} calls done`} />
            <p className="text-center text-sm text-muted-foreground">
              {employees.length - notIn.length} of {employees.length} checked in
              {' · '}
              {total((row) => row.converted)} converted
            </p>
          </>
        )}
        {notIn.length > 0 && <p className="sr-only">Not checked in yet: {notIn.join(', ')}</p>}
        <ul className="space-y-3">
          {employees.map((row) => (
            <li key={row.membershipId ?? row.name} className="flex items-center gap-3">
              <span
                aria-hidden="true"
                className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-secondary text-xs font-semibold text-secondary-foreground"
              >
                {row.name.charAt(0).toUpperCase()}
              </span>
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex items-center justify-between gap-2 text-sm">
                  <span className="truncate font-medium">{row.name}</span>
                  <span className="shrink-0 text-xs text-muted-foreground">
                    {row.checkInAt === null ? 'Not checked in' : `${row.done}/${row.assigned}`}
                  </span>
                </div>
                <ProgressBar done={row.done} total={row.assigned} />
              </div>
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  );
}
