import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { IndianRupee, PackageOpen, Truck, Wallet } from 'lucide-react';
import { Link } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { shortDay, TABLE } from '@/components/ui/data-table';
import { SERIES } from '@/features/dashboard/colors';
import { CampaignTracking } from '@/features/campaigns/CampaignLists';
import { dashboardQueryOptions } from '@/features/dashboard/dashboard-api';
import { Kpi, Panel } from '@/features/dashboard/widgets';
import { ProgressBar } from '@/features/leads/ProgressBar';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  assignStep,
  confirmPayment,
  jobsQueryOptions,
  paymentsQueryOptions,
  recordSpend,
  rejectPayment,
  salesKeys,
  type Job,
  type Payment,
} from '@/features/sales/sales-api';
import { localToday, taskEmployeesQueryOptions, taskKeys } from '@/features/tasks/task-api';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { findWorkspaceByTenantId } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

/** Payments waiting for the owner, and the work that confirmed sales have to deliver. */
export function SalesPage() {
  return (
    <OwnerOnly allow="TASKS_ASSIGN">
      {(tenantId, userSub) => <SalesView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function SalesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const workspaces = useQuery(workspacesQueryOptions(userSub)).data ?? [];
  const isOwner = findWorkspaceByTenantId(workspaces, tenantId)?.role === 'OWNER';
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      Promise.all(
        [salesKeys, taskKeys].map((keys) =>
          queryClient.invalidateQueries({ queryKey: keys.all(userSub, tenantId) }),
        ),
      ),
  });

  return (
    <div className="space-y-5">
      <PageHeader
        title="Sales"
        subtitle="Confirm the money that came in, then hand out the work it pays for."
      />
      <Summary tenantId={tenantId} userSub={userSub} isOwner={isOwner} />
      {change.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(change.error, 'Unable to save this.')}
        </p>
      )}
      {isOwner && (
        <Payments
          tenantId={tenantId}
          userSub={userSub}
          busy={change.isPending}
          run={change.mutate}
        />
      )}
      <Work tenantId={tenantId} userSub={userSub} busy={change.isPending} run={change.mutate} />
      <CampaignTracking tenantId={tenantId} userSub={userSub} />
    </div>
  );
}

function Summary({
  tenantId,
  userSub,
  isOwner,
}: {
  tenantId: string;
  userSub: string | undefined;
  isOwner: boolean;
}) {
  const waiting = useQuery({
    ...paymentsQueryOptions(userSub, tenantId),
    enabled: isOwner && Boolean(userSub),
  }).data?.waiting;
  const jobs = useQuery(jobsQueryOptions(userSub, tenantId)).data;
  const money = useQuery({
    ...dashboardQueryOptions(userSub, tenantId),
    enabled: isOwner && Boolean(userSub),
  }).data?.money;
  const month = money?.days.slice(30) ?? [];
  const before = money?.days.slice(0, 30) ?? [];
  const sum = (days: typeof month) => days.reduce((total, day) => total + day.amount, 0);
  const open = jobs?.filter((job) => !job.done);
  const toGive = open?.flatMap((job) => job.steps).filter((step) => step.state === 'WAITING');

  return (
    <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
      {isOwner && (
        <>
          <Kpi
            label="Waiting to confirm"
            value={
              waiting &&
              formatRupees(waiting.reduce((total, payment) => total + payment.amount, 0))
            }
            icon={Wallet}
            color={SERIES[3]}
            note={`${waiting?.length ?? 0} payment(s)`}
          />
          <Kpi
            label="Confirmed in 30 days"
            value={money ? formatRupees(sum(month)) : undefined}
            icon={IndianRupee}
            color={SERIES[0]}
            change={money ? [sum(month), sum(before)] : undefined}
            note="vs 30 days before"
          />
        </>
      )}
      <Kpi
        label="Steps to assign"
        value={toGive && String(toGive.length)}
        icon={PackageOpen}
        color={SERIES[2]}
        note="nobody has them yet"
      />
      <Kpi
        label="Jobs in progress"
        value={open && String(open.length)}
        icon={Truck}
        color={SERIES[1]}
        note={`${(jobs?.length ?? 0) - (open?.length ?? 0)} delivered`}
      />
    </div>
  );
}

interface PartProps {
  tenantId: string;
  userSub: string | undefined;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}

const soldAs = (payment: Payment) =>
  [payment.serviceName, payment.planName].filter(Boolean).join(' - ') || 'No plan';

function PaymentTable({
  tenantId,
  payments,
  last,
  children,
}: {
  tenantId: string;
  payments: Payment[];
  /** Heading of the final column. */
  last: string;
  children: (payment: Payment) => React.ReactNode;
}) {
  return (
    <div className={TABLE.wrap}>
      <table className={TABLE.table}>
        <thead className={TABLE.head}>
          <tr>
            <th className={TABLE.th}>Client</th>
            <th className={TABLE.th}>Sold</th>
            <th className={TABLE.th}>Seller</th>
            <th className={`${TABLE.th} text-right`}>Amount</th>
            <th className={`${TABLE.th} text-right`}>{last}</th>
          </tr>
        </thead>
        <tbody>
          {payments.map((payment) => (
            <tr key={payment.id} className={TABLE.row}>
              <td className={`${TABLE.td} whitespace-nowrap`}>
                <Link
                  to={`/workspaces/${tenantId}/leads/${payment.leadId}`}
                  className="font-semibold text-primary underline-offset-4 hover:underline"
                >
                  {payment.phone}
                </Link>
                <span className="block text-xs text-muted-foreground">
                  {shortDay(payment.paidOn)}
                </span>
              </td>
              <td className={TABLE.td}>
                {soldAs(payment)}
                {payment.incentive > 0 && (
                  <span className="block text-xs text-muted-foreground">
                    incentive {formatRupees(payment.incentive)}
                  </span>
                )}
              </td>
              <td className={TABLE.td}>{payment.seller ?? '—'}</td>
              <td className={`${TABLE.td} text-right font-semibold tabular-nums`}>
                {formatRupees(payment.amount)}
                {payment.planPrice != null && payment.planPrice !== payment.amount && (
                  <span className="block text-xs font-medium text-amber-700">
                    plan is {formatRupees(payment.planPrice)}
                  </span>
                )}
                <span className="block text-xs font-normal text-muted-foreground">
                  {payment.reference ?? 'no reference'}
                  {payment.recordedBy && ` · recorded by ${payment.recordedBy}`}
                </span>
              </td>
              <td className={`${TABLE.td} text-right`}>{children(payment)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Payments({ tenantId, userSub, busy, run }: PartProps) {
  const query = useQuery(paymentsQueryOptions(userSub, tenantId));

  return (
    <Panel title="Payments to confirm">
      <div className="space-y-4">
        <p className="text-sm text-muted-foreground">
          Check the money has arrived. Only confirmed payments count as revenue.
        </p>
        {query.isError && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(query.error, 'Unable to load payments.')}
          </p>
        )}
        {query.data?.waiting.length === 0 && (
          <p className="rounded-lg bg-green-50 p-4 text-sm text-green-800">Nothing is waiting.</p>
        )}
        {query.data && query.data.waiting.length > 0 && (
          <PaymentTable tenantId={tenantId} payments={query.data.waiting} last="Action">
            {(payment) => (
              <span className="flex justify-end gap-2">
                <Button
                  type="button"
                  size="sm"
                  disabled={busy}
                  onClick={() => {
                    if (window.confirm(`Has ${formatRupees(payment.amount)} reached you?`)) {
                      run(() => confirmPayment(tenantId, payment.id));
                    }
                  }}
                >
                  Confirm
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  disabled={busy}
                  onClick={() => {
                    const reason = window.prompt('Why is this rejected? (optional)');
                    if (reason !== null) {
                      run(() => rejectPayment(tenantId, payment.id, reason));
                    }
                  }}
                >
                  Reject
                </Button>
              </span>
            )}
          </PaymentTable>
        )}
        {query.data && query.data.decided.length > 0 && (
          <details>
            <summary className="cursor-pointer text-sm text-muted-foreground">
              Recently decided
            </summary>
            <div className="mt-3">
              <PaymentTable tenantId={tenantId} payments={query.data.decided} last="Result">
                {(payment) => (
                  <>
                    <Badge
                      className={
                        payment.status === 'CONFIRMED'
                          ? 'bg-green-100 text-green-800'
                          : 'bg-red-100 text-red-800'
                      }
                    >
                      {payment.status === 'CONFIRMED' ? 'Confirmed' : 'Rejected'}
                    </Badge>
                    {payment.decidedBy && payment.decidedAt && (
                      <span className="block text-xs text-muted-foreground">
                        {payment.decidedBy}, {shortDay(payment.decidedAt.slice(0, 10))}
                      </span>
                    )}
                    {payment.rejectReason && (
                      <span className="block text-xs text-muted-foreground">
                        {payment.rejectReason}
                      </span>
                    )}
                  </>
                )}
              </PaymentTable>
            </div>
          </details>
        )}
      </div>
    </Panel>
  );
}

function Work({ tenantId, userSub, busy, run }: PartProps) {
  const jobs = useQuery(jobsQueryOptions(userSub, tenantId));
  const employees = useQuery(taskEmployeesQueryOptions(userSub, tenantId)).data ?? [];
  const open = jobs.data?.filter((job) => !job.done) ?? [];
  const delivered = jobs.data?.filter((job) => job.done) ?? [];

  return (
    <section className="space-y-3">
      <h2 className="text-lg font-semibold">New work</h2>
      {jobs.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(jobs.error, 'Unable to load the work.')}
        </p>
      )}
      {jobs.data && open.length === 0 && (
        <p className="rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">
          Nothing to deliver right now.
        </p>
      )}
      <ul className="grid items-start gap-3 xl:grid-cols-2">
        {open.map((job) => (
          <li key={job.id}>
            <JobCard
              tenantId={tenantId}
              job={job}
              spend={<Spend tenantId={tenantId} job={job} busy={busy} run={run} />}
            >
              {(step) => (
                <Assign
                  stepTitle={step.title}
                  employees={employees}
                  busy={busy}
                  onAssign={(member, date) =>
                    run(() => assignStep(tenantId, step.id, member, date))
                  }
                />
              )}
            </JobCard>
          </li>
        ))}
      </ul>
      {delivered.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm text-muted-foreground">
            Delivered ({delivered.length})
          </summary>
          <ul className="mt-2 space-y-1 text-sm">
            {delivered.map((job) => (
              <li key={job.id} className="space-y-1">
                {job.title} · {job.phone}
                <Spend tenantId={tenantId} job={job} busy={busy} run={run} />
              </li>
            ))}
          </ul>
        </details>
      )}
    </section>
  );
}

const STATES = {
  SELLER: ['With seller', 'bg-violet-100 text-violet-800', 'bg-violet-500'],
  LOCKED: ['Later', 'bg-slate-100 text-slate-600', 'bg-slate-300'],
  WAITING: ['To assign', 'bg-amber-100 text-amber-900', 'bg-amber-500'],
  ASSIGNED: ['Assigned', 'bg-sky-100 text-sky-800', 'bg-sky-500'],
  DONE: ['Done', 'bg-green-100 text-green-800', 'bg-green-600'],
};

/** What a sale really cost, where that differs from the plan. */
function Spend({
  tenantId,
  job,
  busy,
  run,
}: {
  tenantId: string;
  job: Job;
  busy: boolean;
  run: PartProps['run'];
}) {
  const [values, setValues] = useState<Record<number, string>>(() =>
    Object.fromEntries(
      (job.costs ?? []).map((cost) => [cost.line, cost.actual === null ? '' : String(cost.actual)]),
    ),
  );
  if (!job.costs?.length) {
    return null;
  }
  return (
    <details>
      <summary className="cursor-pointer text-xs text-muted-foreground">Actual spend</summary>
      <div className="mt-2 flex flex-wrap items-end gap-2">
        {job.costs.map((cost) => (
          <label key={cost.line} className="block text-xs">
            {cost.name} (planned {formatRupees(cost.planned)})
            <input
              type="number"
              min="0"
              step="0.01"
              value={values[cost.line] ?? ''}
              onChange={(event) => setValues({ ...values, [cost.line]: event.target.value })}
              className={`${INPUT} mt-1 block w-40`}
            />
          </label>
        ))}
        <Button
          type="button"
          size="sm"
          variant="outline"
          disabled={busy}
          onClick={() =>
            run(() =>
              recordSpend(
                tenantId,
                job.id,
                Object.fromEntries(
                  Object.entries(values)
                    .filter(([, value]) => value !== '')
                    .map(([line, value]) => [line, Number(value)]),
                ),
              ),
            )
          }
        >
          Save spend
        </Button>
      </div>
    </details>
  );
}

function JobCard({
  tenantId,
  job,
  spend,
  children,
}: {
  tenantId: string;
  spend: React.ReactNode;
  job: Job;
  children: (step: Job['steps'][number]) => React.ReactNode;
}) {
  const done = job.steps.filter((step) => step.state === 'DONE').length;
  return (
    <Card className="transition-shadow hover:shadow-md">
      <CardContent className="space-y-4 p-5">
        <div className="space-y-2">
          <div className="flex items-start justify-between gap-3">
            <h3 className="font-semibold">
              {job.title}
              <span className="block text-sm font-normal text-muted-foreground">{job.phone}</span>
            </h3>
            <span className="whitespace-nowrap text-xs text-muted-foreground">
              {done} of {job.steps.length} done
            </span>
          </div>
          <ProgressBar done={done} total={job.steps.length} />
        </div>
        <ol>
          {job.steps.map((step, index) => {
            const [label, badge, dot] = STATES[step.state];
            return (
              <li key={step.id} className="relative space-y-2 pb-4 pl-6 text-sm last:pb-0">
                <span
                  aria-hidden="true"
                  className={`absolute left-0 top-1 h-3 w-3 rounded-full ${dot}`}
                />
                {index < job.steps.length - 1 && (
                  <span aria-hidden="true" className="absolute bottom-0 left-[5px] top-5 w-px bg-border" />
                )}
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-medium">{step.title}</span>
                  <Badge className={badge}>{label}</Badge>
                  {step.assignee && step.date && (
                    <span className="text-muted-foreground">
                      {step.assignee} · {shortDay(step.date)}
                    </span>
                  )}
                </div>
                {step.type === 'AD_CAMPAIGN' && step.state !== 'LOCKED' && (
                  <Link
                    to={`/workspaces/${tenantId}/campaigns/${step.id}`}
                    className="inline-block text-primary underline-offset-4 hover:underline"
                  >
                    Budget, files and progress
                  </Link>
                )}
                {step.state === 'SELLER' && (
                  <Link
                    to={`/workspaces/${tenantId}/leads/${job.leadId}/work`}
                    className="inline-block text-primary underline-offset-4 hover:underline"
                  >
                    Open the client&apos;s page
                  </Link>
                )}
                {step.state === 'WAITING' && children(step)}
              </li>
            );
          })}
        </ol>
        {spend}
      </CardContent>
    </Card>
  );
}

function Assign({
  stepTitle,
  employees,
  busy,
  onAssign,
}: {
  stepTitle: string;
  employees: { membershipId: string; name: string }[];
  busy: boolean;
  onAssign: (membershipId: string, date: string) => void;
}) {
  const [member, setMember] = useState('');
  const [date, setDate] = useState(localToday);

  return (
    <div className="flex flex-wrap items-center gap-2">
      <select
        aria-label={`Employee for ${stepTitle}`}
        value={member}
        onChange={(event) => setMember(event.target.value)}
        className={INPUT}
      >
        <option value="">Choose employee...</option>
        {employees.map((person) => (
          <option key={person.membershipId} value={person.membershipId}>
            {person.name}
          </option>
        ))}
      </select>
      <input
        type="date"
        aria-label={`Day for ${stepTitle}`}
        min={localToday()}
        value={date}
        onChange={(event) => setDate(event.target.value)}
        className={INPUT}
      />
      <Button
        type="button"
        size="sm"
        disabled={!member || !date || busy}
        onClick={() => onAssign(member, date)}
      >
        Assign
      </Button>
    </div>
  );
}
