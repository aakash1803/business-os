import { useQuery } from '@tanstack/react-query';
import { AlarmClock, PhoneCall, Trophy, UserCheck } from 'lucide-react';
import { Link } from 'react-router-dom';
import { StatTile } from '@/components/ui/stat-tile';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { teamProgressQueryOptions, type TeamProgress } from '@/features/leads/progress-api';
import { revenueQueryOptions } from '@/features/leads/revenue-api';
import { RevenueChart } from '@/features/leads/RevenueChart';
import { ProgressBar } from '@/features/leads/ProgressBar';
import { getErrorMessage } from '@/lib/errors';

const REFRESH_MS = 60_000;

/** The team's day at a glance, for the owner's dashboard. */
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
  const revenue = useQuery({
    ...revenueQueryOptions(userSub, tenantId, ''),
    refetchInterval: REFRESH_MS,
  }).data;
  const employees = query.data?.employees;
  const total = (value: (row: TeamProgress['employees'][number]) => number) =>
    employees?.reduce((sum, row) => sum + value(row), 0);
  const notIn = employees?.filter((row) => row.checkInAt === null).map((row) => row.name) ?? [];

  const checkedIn = employees && employees.length - notIn.length;
  const done = total((row) => row.done);
  const assigned = total((row) => row.assigned);

  const tiles = [
    {
      label: 'Checked in',
      value: employees && `${checkedIn} of ${employees.length}`,
      icon: UserCheck,
      tone: 'sky' as const,
    },
    {
      label: 'Calls done',
      value: employees && `${done} of ${assigned}`,
      icon: PhoneCall,
      tone: 'indigo' as const,
    },
    {
      label: 'Overdue follow-ups',
      value: total((row) => row.overdue ?? 0),
      icon: AlarmClock,
      tone: 'amber' as const,
    },
    {
      label: 'Converted',
      value: total((row) => row.converted),
      icon: Trophy,
      tone: 'green' as const,
    },
  ];

  return (
    <div className="space-y-6">
      {query.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, "Unable to load today's numbers.")}
        </p>
      )}
      <section aria-label="Today" className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        {tiles.map((tile) => (
          <StatTile key={tile.label} {...tile} />
        ))}
      </section>

      <div className="grid items-start gap-6 xl:grid-cols-5">
        <div className="xl:col-span-3">{revenue && <RevenueChart revenue={revenue} />}</div>
        <Card className="xl:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between space-y-0">
            <CardTitle className="text-lg">Team today</CardTitle>
            <Link
              to={`/workspaces/${tenantId}/progress`}
              className="text-sm font-medium text-primary underline-offset-4 hover:underline"
            >
              See team progress
            </Link>
          </CardHeader>
          <CardContent>
            {employees && employees.length === 0 && (
              <p className="text-sm text-muted-foreground">No employees yet.</p>
            )}
            {notIn.length > 0 && <p className="sr-only">Not checked in yet: {notIn.join(', ')}</p>}
            <ul className="space-y-4">
              {employees?.map((row) => (
                <li key={row.membershipId ?? row.name} className="flex items-center gap-3">
                  <span
                    aria-hidden="true"
                    className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-secondary font-semibold text-secondary-foreground"
                  >
                    {row.name.charAt(0).toUpperCase()}
                  </span>
                  <div className="min-w-0 flex-1 space-y-1.5">
                    <div className="flex items-center justify-between gap-2 text-sm">
                      <span className="truncate font-medium">{row.name}</span>
                      {row.checkInAt === null ? (
                        <span className="shrink-0 text-muted-foreground">Not checked in</span>
                      ) : (
                        <span className="shrink-0 text-muted-foreground">
                          {row.done} of {row.assigned} calls
                        </span>
                      )}
                    </div>
                    <ProgressBar done={row.done} total={row.assigned} />
                  </div>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
