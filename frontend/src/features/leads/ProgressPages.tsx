import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, ChevronLeft, ChevronRight } from 'lucide-react';
import { Link, Navigate, useParams, useSearchParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { formatClockTime } from '@/features/attendance/attendance-api';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatLeadStatus, type CallOutcome } from '@/features/leads/lead-api';
import {
  employeeProgressQueryOptions,
  myHistoryQueryOptions,
  type EmployeeProgress,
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
    <OwnerOnly>
      {(tenantId, userSub) => <TeamView tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

/** One employee's list for a day. Owner only. */
export function EmployeeProgressPage() {
  const { membershipId = '' } = useParams<{ membershipId: string }>();
  return (
    <OwnerOnly>
      {(tenantId, userSub) => (
        <EmployeeView tenantId={tenantId} userSub={userSub} membershipId={membershipId} />
      )}
    </OwnerOnly>
  );
}

function OwnerOnly({
  children,
}: {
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
        context.role === 'OWNER' ? (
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

function DateInput({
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
      <input
        type="date"
        aria-label="Date"
        value={value}
        max={max}
        onChange={(event) => onChange(event.target.value)}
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
  const clock = (value: string | null) =>
    value && data ? formatClockTime(value, data.timezone) : '—';

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1.5">
          <CardTitle className="text-lg">Team progress</CardTitle>
          <CardDescription>
            Calls as recorded by employees. Tap a name to see their list.
          </CardDescription>
        </div>
        <DateInput value={date || data?.date || ''} max={data?.today} onChange={setDate} />
      </CardHeader>
      <CardContent>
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
          <div className="overflow-x-auto">
            <table className="w-full whitespace-nowrap text-left text-sm">
              <thead className="border-b text-muted-foreground">
                <tr>
                  {[
                    'Employee',
                    'Checked in',
                    'Checked out',
                    'Assigned',
                    'Done',
                    'Pending',
                    'Overdue',
                    'Converted',
                    'Calls',
                    ...OUTCOMES.map(formatLeadStatus),
                  ].map((heading) => (
                    <th key={heading} className="py-2 pr-4 font-medium">
                      {heading}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y">
                {data.employees.map((row) => (
                  <tr key={row.membershipId}>
                    <td className="py-3 pr-4">
                      <Link
                        to={`/workspaces/${tenantId}/progress/${row.membershipId}?date=${data.date}`}
                        className="font-medium text-primary underline-offset-4 hover:underline"
                      >
                        {row.name}
                      </Link>
                    </td>
                    <td className="py-3 pr-4">{clock(row.checkInAt)}</td>
                    <td className="py-3 pr-4">{clock(row.checkOutAt)}</td>
                    <td className="py-3 pr-4">{row.assigned}</td>
                    <td className="py-3 pr-4">{row.done}</td>
                    <td className="py-3 pr-4">{row.pending}</td>
                    <td className="py-3 pr-4">{row.overdue ?? '—'}</td>
                    <td className="py-3 pr-4">{row.converted}</td>
                    <td className="py-3 pr-4">{row.calls}</td>
                    {OUTCOMES.map((outcome) => (
                      <td key={outcome} className="py-3 pr-4 text-muted-foreground">
                        {row.outcomes[outcome] ?? 0}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </CardContent>
    </Card>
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
                    {formatLeadStatus(item.outcome)} at{' '}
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
