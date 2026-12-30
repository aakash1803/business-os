import { can } from '@/features/workspaces/workspace-state';
import type { Permission } from '@/types/workspace';
import { useQuery } from '@tanstack/react-query';
import {
  AlarmClock,
  ArrowLeft,
  ChevronLeft,
  ChevronRight,
  PhoneCall,
  Trophy,
  UserCheck,
} from 'lucide-react';
import { Link, Navigate, useParams, useSearchParams } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { DayInput } from '@/components/ui/day-input';
import { DayTasks } from '@/features/tasks/DayTasks';
import { teamTasksQueryOptions } from '@/features/tasks/task-api';
import { Badge } from '@/components/ui/badge';
import { StatTile } from '@/components/ui/stat-tile';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { formatClockTime } from '@/features/attendance/attendance-api';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatOutcome, type CallOutcome } from '@/features/leads/lead-api';
import { ProgressBar } from '@/features/leads/ProgressBar';
import {
  employeeProgressQueryOptions,
  myHistoryQueryOptions,
  type EmployeeProgress,
  type TeamProgress,
  teamProgressQueryOptions,
} from '@/features/leads/progress-api';
import { StatusBadge } from '@/features/leads/StatusBadge';
import { getErrorMessage } from '@/lib/errors';

const OUTCOMES: CallOutcome[] = [
  'CONNECTED',
  'NO_ANSWER',
  'BUSY',
  'SWITCHED_OFF',
  'WRONG_NUMBER',
];
// Keeps today's numbers current while the team works.
const REFRESH_MS = 60_000;

/** Every employee's work for a day. Owner only. */
export function TeamProgressPage() {
  return (
    <OwnerOnly allow="LEADS_VIEW_ALL">
      {(tenantId, userSub) => <TeamView tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

/** One employee's list for a day. Owner only. */
export function EmployeeProgressPage() {
  const { membershipId = '' } = useParams<{ membershipId: string }>();
  return (
    <OwnerOnly allow="LEADS_VIEW_ALL">
      {(tenantId, userSub) => (
        <EmployeeView tenantId={tenantId} userSub={userSub} membershipId={membershipId} />
      )}
    </OwnerOnly>
  );
}

export function OwnerOnly({
  allow,
  children,
}: {
  /** A permission that also opens the page to an employee. */
  allow?: Permission;
  children: (tenantId: string, userSub: string | undefined) => React.ReactNode;
}) {
  const { tenantId } = useParams<{ tenantId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading progress..."
      errorTitle="Unable to load progress"
    >
      {(context, { userSub }) =>
        (allow ? can(context, allow) : context.role === 'OWNER') ? (
          children(context.tenantId, userSub)
        ) : (
          <Navigate to={`/workspaces/${context.tenantId}`} replace />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

/** The chosen day lives in the address, so it survives moving between these pages. */
function useDateParam(): [string, (date: string) => void] {
  const [params, setParams] = useSearchParams();
  return [params.get('date') ?? '', (date) => setParams(date ? { date } : {}, { replace: true })];
}

/** The day before or after, as yyyy-mm-dd. */
function shiftDay(date: string, days: number): string {
  const moved = new Date(`${date}T00:00:00Z`);
  moved.setUTCDate(moved.getUTCDate() + days);
  return moved.toISOString().slice(0, 10);
}

export function DateInput({
  value,
  max,
  onChange,
}: {
  value: string;
  max?: string;
  onChange: (date: string) => void;
}) {
  return (
    <div className="flex items-center gap-2">
      <Button
        type="button"
        variant="outline"
        size="icon"
        aria-label="Previous day"
        disabled={!value}
        onClick={() => onChange(shiftDay(value, -1))}
      >
        <ChevronLeft className="h-4 w-4" aria-hidden="true" />
      </Button>
      <DayInput
        aria-label="Date"
        value={value}
        max={max}
        onChange={onChange}
        className="h-9 rounded-md border border-input bg-background px-3 text-sm"
      />
      <Button
        type="button"
        variant="outline"
        size="icon"
        aria-label="Next day"
        disabled={!value || !max || value >= max}
        onClick={() => onChange(shiftDay(value, 1))}
      >
        <ChevronRight className="h-4 w-4" aria-hidden="true" />
      </Button>
    </div>
  );
}

function TeamView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [date, setDate] = useDateParam();
  const query = useQuery({
    ...teamProgressQueryOptions(userSub, tenantId, date),
    refetchInterval: REFRESH_MS,
  });
  const data = query.data;
  const dayTasks = useQuery({
    ...teamTasksQueryOptions(userSub, tenantId, date),
    refetchInterval: REFRESH_MS,
  }).data;
  const rows = data?.employees;
  const clock = (value: string | null) =>
    value && data ? formatClockTime(value, data.timezone) : '—';
  const total = (value: (row: TeamProgress['employees'][number]) => number) =>
    rows?.reduce((sum, row) => sum + value(row), 0);
  const isToday = data?.date === data?.today;

  return (
    <div className="space-y-6">
      <PageHeader
        title="Team progress"
        subtitle="Each person's tasks and calls. Tap a name to see their calling list."
        action={
          <div className="self-start rounded-xl bg-card p-1.5">
            <DateInput value={date || data?.date || ''} max={data?.today} onChange={setDate} />
          </div>
        }
      />
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatTile
          label="Checked in"
          value={rows && `${rows.filter((row) => row.checkInAt).length} of ${rows.length}`}
          icon={UserCheck}
          tone="sky"
        />
        <StatTile
          label="Calls done"
          value={rows && `${total((row) => row.done)} of ${total((row) => row.assigned)}`}
          icon={PhoneCall}
          tone="indigo"
        />
        <StatTile
          label="Overdue follow-ups"
          value={isToday ? total((row) => row.overdue ?? 0) : undefined}
          icon={AlarmClock}
          tone="amber"
        />
        <StatTile
          label="Converted"
          value={total((row) => row.converted)}
          icon={Trophy}
          tone="green"
        />
      </div>
      {query.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load progress.')}
        </p>
      ) : !data ? (
        <p role="status" className="text-sm text-muted-foreground">
          Loading progress...
        </p>
      ) : data.employees.length === 0 ? (
        <p className="text-sm text-muted-foreground">No employees yet.</p>
      ) : (
        <ul className="grid gap-4 xl:grid-cols-2">
          {data.employees.map((row) => (
            <li key={row.membershipId}>
              <Card className="h-full transition-shadow hover:shadow-md">
                <CardContent className="space-y-4 p-5">
                  <div className="flex items-center gap-3">
                    <span
                      aria-hidden="true"
                      className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-secondary font-semibold text-secondary-foreground"
                    >
                      {row.name.charAt(0).toUpperCase()}
                    </span>
                    <div className="min-w-0">
                      <Link
                        to={`/workspaces/${tenantId}/progress/${row.membershipId}?date=${data.date}`}
                        className="block truncate font-semibold text-primary underline-offset-4 hover:underline"
                      >
                        {row.name}
                      </Link>
                      <p className="text-sm text-muted-foreground">
                        {row.checkInAt
                          ? `In ${clock(row.checkInAt)} · Out ${clock(row.checkOutAt)}`
                          : 'Not checked in'}
                      </p>
                    </div>
                  </div>
                  {dayTasks && (
                    <DayTasks
                      tasks={
                        dayTasks.find((day) => day.membershipId === row.membershipId)?.tasks ?? []
                      }
                    />
                  )}
                  <div className="space-y-1.5">
                    <p className="text-sm">
                      <span className="font-semibold">
                        Calls {row.done} of {row.assigned}
                      </span>{' '}
                      done · {row.pending} pending
                    </p>
                    <ProgressBar done={row.done} total={row.assigned} />
                  </div>
                  <dl className="grid grid-cols-3 gap-2 text-center">
                    {[
                      ['Calls', row.calls],
                      ['Overdue', row.overdue ?? '—'],
                      ['Converted', row.converted],
                    ].map(([label, value]) => (
                      <div key={label} className="rounded-lg bg-muted p-2">
                        <dd className="text-lg font-semibold">{value}</dd>
                        <dt className="text-xs text-muted-foreground">{label}</dt>
                      </div>
                    ))}
                  </dl>
                  <p className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground">
                    {OUTCOMES.map((outcome) => (
                      <span key={outcome}>
                        {formatOutcome(outcome)}: {row.outcomes[outcome] ?? 0}
                      </span>
                    ))}
                  </p>
                </CardContent>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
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
  const [date, setDate] = useDateParam();
  const query = useQuery({
    ...employeeProgressQueryOptions(userSub, tenantId, membershipId, date),
    refetchInterval: REFRESH_MS,
  });

  return (
    <div className="space-y-4">
      <Link
        to={`/workspaces/${tenantId}/progress${date ? `?date=${date}` : ''}`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to team progress
      </Link>
      <DayList
        tenantId={tenantId}
        title={query.data?.name ?? 'Employee'}
        query={query}
        date={date}
        onDate={setDate}
      />
    </div>
  );
}

/** An employee's own past days. */
export function MyHistoryPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading history..."
      errorTitle="Unable to load history"
    >
      {(context, { userSub }) => <HistoryView tenantId={context.tenantId} userSub={userSub} />}
    </TenantWorkspaceBoundary>
  );
}

function HistoryView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [date, setDate] = useDateParam();
  const query = useQuery(myHistoryQueryOptions(userSub, tenantId, date));

  return (
    <div className="space-y-4">
      <Link
        to={`/workspaces/${tenantId}/today`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to today's calls
      </Link>
      <DayList tenantId={tenantId} title="My history" query={query} date={date} onDate={setDate} />
    </div>
  );
}

function DayList({
  tenantId,
  title,
  query,
  date,
  onDate,
}: {
  tenantId: string;
  title: string;
  query: { data: EmployeeProgress | undefined; isError: boolean; error: unknown };
  date: string;
  onDate: (date: string) => void;
}) {
  const data = query.data;
  const done = data?.items.filter((item) => item.done).length ?? 0;

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1.5">
          <CardTitle className="text-lg">{title}</CardTitle>
          <CardDescription>
            {data ? `${done} of ${data.items.length} done. Status is as of now.` : 'Loading...'}
          </CardDescription>
        </div>
        <DateInput value={date || data?.date || ''} max={data?.today} onChange={onDate} />
      </CardHeader>
      <CardContent>
        {query.isError ? (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(query.error, 'Unable to load this day.')}
          </p>
        ) : data && data.items.length === 0 ? (
          <p className="text-sm text-muted-foreground">No leads on this day.</p>
        ) : (
          <ul className="divide-y">
            {data?.items.map((item) => (
              <li key={item.lead.id} className="space-y-1 py-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <Link
                    to={`/workspaces/${tenantId}/leads/${item.lead.id}`}
                    className="font-medium text-primary underline-offset-4 hover:underline"
                  >
                    {item.lead.phone}
                  </Link>
                  <span className="flex flex-wrap gap-2">
                    <Badge
                      variant="secondary"
                      className={item.done ? 'bg-green-100 text-green-800' : undefined}
                    >
                      {item.done ? 'Done' : 'Not done'}
                    </Badge>
                    <StatusBadge status={item.lead.status} />
                  </span>
                </div>
                {item.outcome && item.calledAt && (
                  <p className="text-muted-foreground">
                    {formatOutcome(item.outcome)} at{' '}
                    {formatClockTime(item.calledAt, data.timezone)}
                    {item.note && ` · ${item.note}`}
                  </p>
                )}
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
