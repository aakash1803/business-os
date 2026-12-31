import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { IndianRupee, PackageOpen, Truck, Wallet } from 'lucide-react';
import { Link } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { shortDay, TABLE } from '@/components/ui/data-table';
import { SERIES } from '@/features/dashboard/colors';
import { CampaignTracking } from '@/features/campaigns/CampaignLists';
import { dashboardQueryOptions } from '@/features/dashboard/dashboard-api';
import { Kpi, Panel } from '@/features/dashboard/widgets';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  confirmPayment,
  paymentsQueryOptions,
  rejectPayment,
  salesKeys,
  type Payment,
} from '@/features/sales/sales-api';
import { boardQueryOptions } from '@/features/work/board-api';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { findWorkspaceByTenantId } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';

/** Payments waiting for the owner, and how the ad campaigns are doing. */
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
      queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) }),
  });

  return (
    <div className="space-y-5">
      <PageHeader
        title="Sales"
        subtitle="Confirm the money that came in. The work itself is on the Work page."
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
  const cards = useQuery(boardQueryOptions(userSub, tenantId)).data?.cards;
  const money = useQuery({
    ...dashboardQueryOptions(userSub, tenantId),
    enabled: isOwner && Boolean(userSub),
  }).data?.money;
  const month = money?.days.slice(30) ?? [];
  const before = money?.days.slice(0, 30) ?? [];
  const sum = (days: typeof month) => days.reduce((total, day) => total + day.amount, 0);
  const open = cards?.filter((card) => card.status !== 'DONE' && card.status !== 'CANCELLED');
  const unpaid = cards?.filter((card) => !card.paid && card.status !== 'CANCELLED');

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
        label="Open work"
        value={open && String(open.length)}
        icon={Truck}
        color={SERIES[1]}
        note="not done yet"
      />
      <Kpi
        label="Work not paid for"
        value={unpaid && String(unpaid.length)}
        icon={PackageOpen}
        color={SERIES[2]}
        note="see the Work page"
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
