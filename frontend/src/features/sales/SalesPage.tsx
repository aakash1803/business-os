import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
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
    <div className="space-y-6">
      <h1 className="text-2xl font-bold tracking-tight text-slate-900">Sales</h1>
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
    </div>
  );
}

interface PartProps {
  tenantId: string;
  userSub: string | undefined;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}

function describe(payment: Payment): string {
  const sold = [payment.serviceName, payment.planName].filter(Boolean).join(' - ');
  return [
    formatRupees(payment.amount),
    sold,
    payment.seller && `sold by ${payment.seller}`,
    payment.paidOn,
  ]
    .filter(Boolean)
    .join(' · ');
}

function Payments({ tenantId, userSub, busy, run }: PartProps) {
  const query = useQuery(paymentsQueryOptions(userSub, tenantId));
  const lead = (payment: Payment) => (
    <Link
      to={`/workspaces/${tenantId}/leads/${payment.leadId}`}
      className="font-semibold text-primary underline-offset-4 hover:underline"
    >
      {payment.phone}
    </Link>
  );

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Payments to confirm</CardTitle>
        <p className="text-sm text-muted-foreground">
          Check the money has arrived. Only confirmed payments count as revenue.
        </p>
      </CardHeader>
      <CardContent className="space-y-4">
        {query.isError && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(query.error, 'Unable to load payments.')}
          </p>
        )}
        {query.data?.waiting.length === 0 && (
          <p className="text-sm text-muted-foreground">Nothing is waiting.</p>
        )}
        <ul className="divide-y">
          {query.data?.waiting.map((payment) => (
            <li key={payment.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
              <span className="text-sm">
                {lead(payment)}
                <span className="block text-muted-foreground">
                  {describe(payment)}
                  {payment.incentive > 0 && ` · incentive ${formatRupees(payment.incentive)}`}
                </span>
              </span>
              <span className="flex gap-2">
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
            </li>
          ))}
        </ul>
        {query.data && query.data.decided.length > 0 && (
          <details>
            <summary className="cursor-pointer text-sm text-muted-foreground">
              Recently decided
            </summary>
            <ul className="mt-2 space-y-2 text-sm">
              {query.data.decided.map((payment) => (
                <li key={payment.id}>
                  {lead(payment)}{' '}
                  <Badge variant="secondary">
                    {payment.status === 'CONFIRMED' ? 'Confirmed' : 'Rejected'}
                  </Badge>
                  <span className="text-muted-foreground">
                    {' '}
                    {describe(payment)}
                    {payment.rejectReason && ` · ${payment.rejectReason}`}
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
        <p className="text-sm text-muted-foreground">Nothing to deliver right now.</p>
      )}
      <ul className="grid items-start gap-3 xl:grid-cols-2">
        {open.map((job) => (
          <li key={job.id}>
            <JobCard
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

const STATES = { LOCKED: 'Later', WAITING: 'To assign', ASSIGNED: 'Assigned', DONE: 'Done' };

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
  job,
  spend,
  children,
}: {
  spend: React.ReactNode;
  job: Job;
  children: (step: Job['steps'][number]) => React.ReactNode;
}) {
  return (
    <Card>
      <CardContent className="space-y-3 pt-6">
        <h3 className="font-semibold">
          {job.title} <span className="text-muted-foreground">· {job.phone}</span>
        </h3>
        <ol className="space-y-3">
          {job.steps.map((step) => (
            <li key={step.id} className="space-y-1.5 text-sm">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-medium">{step.title}</span>
                <Badge variant={step.state === 'WAITING' ? 'default' : 'secondary'}>
                  {STATES[step.state]}
                </Badge>
                {step.assignee && (
                  <span className="text-muted-foreground">
                    {step.assignee} · {step.date}
                  </span>
                )}
              </div>
              {step.state === 'WAITING' && children(step)}
            </li>
          ))}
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
