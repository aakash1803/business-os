import { useQuery } from '@tanstack/react-query';
import {
  AlarmClock,
  BadgeCheck,
  CheckCircle2,
  Gift,
  IndianRupee,
  PackageOpen,
  ShoppingBag,
  TrendingUp,
  UserPlus,
  Wallet,
  type LucideIcon,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { Donut, Empty, Heatmap, Sparkline, TrendChart } from '@/features/dashboard/charts';
import { SERIES } from '@/features/dashboard/colors';
import { dashboardQueryOptions, LIVE_MS, type Dashboard } from '@/features/dashboard/dashboard-api';
import { Kpi, Panel } from '@/features/dashboard/widgets';
import { OwnerSummary } from '@/features/leads/OwnerSummary';
import { teamProgressQueryOptions } from '@/features/leads/progress-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { owedQueryOptions, profitQueryOptions } from '@/features/sales/money-api';
import { jobsQueryOptions, paymentsQueryOptions } from '@/features/sales/sales-api';
import { can } from '@/features/workspaces/workspace-state';
import type { WorkspaceSummary } from '@/types/workspace';
import { getErrorMessage } from '@/lib/errors';

const count = (value: number) => value.toLocaleString('en-IN');
/** Short enough for the middle of a ring: ₹1.2L, ₹45K. */
const compactRupees = (value: number) =>
  `₹${value.toLocaleString('en-IN', { notation: 'compact', maximumFractionDigits: 1 })}`;

const shift = (date: string, days: number) =>
  new Date(Date.parse(`${date}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);

/** The business at a glance, refreshing by itself. */
export function OwnerDashboard({
  workspace,
  userSub,
}: {
  workspace: WorkspaceSummary;
  userSub: string | undefined;
}) {
  const tenantId = workspace.tenantId;
  const owner = workspace.role === 'OWNER';
  const base = `/workspaces/${tenantId}`;
  const query = useQuery(dashboardQueryOptions(userSub, tenantId));
  const data = query.data;
  const today = data?.today ?? '';
  // Profit is the owner's alone; the server refuses anyone else.
  const profit = useQuery({
    ...profitQueryOptions(userSub, tenantId, today && shift(today, -29), today),
    enabled: owner && Boolean(today),
    refetchInterval: LIVE_MS,
  }).data;
  const profitBefore = useQuery({
    ...profitQueryOptions(
      userSub,
      tenantId,
      today && shift(today, -59),
      today && shift(today, -30),
    ),
    enabled: owner && Boolean(today),
  }).data;

  const days = data?.money?.days ?? [];
  const now = days.slice(30);
  const before = days.slice(0, 30);
  const sum = (rows: typeof days, key: 'amount' | 'sales') =>
    rows.reduce((total, row) => total + row[key], 0);
  const revenue = sum(now, 'amount');
  const sales = sum(now, 'sales');

  return (
    <div className="space-y-5">
      <p className="flex items-center justify-end gap-2 text-xs text-muted-foreground">
        <span className="relative flex h-2 w-2" aria-hidden="true">
          <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-green-500 opacity-60" />
          <span className="relative inline-flex h-2 w-2 rounded-full bg-green-600" />
        </span>
        Live
        {query.dataUpdatedAt > 0 &&
          ` · updated ${new Date(query.dataUpdatedAt).toLocaleTimeString('en-IN', { timeStyle: 'short' })}`}
      </p>
      {query.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load the dashboard.')}
        </p>
      )}

      <section aria-label="Last 30 days" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {data?.money && (
          <>
            <Kpi
              label="Revenue"
              value={formatRupees(revenue)}
              icon={IndianRupee}
              color={SERIES[0]}
              change={[revenue, sum(before, 'amount')]}
              note="vs 30 days before"
              chart={<Sparkline values={now.map((day) => day.amount)} color={SERIES[0]} />}
            />
            <Kpi
              label="Sales"
              value={count(sales)}
              icon={ShoppingBag}
              color={SERIES[2]}
              change={[sales, sum(before, 'sales')]}
              note={sales ? `average ${formatRupees(revenue / sales)}` : 'last 30 days'}
              chart={<Sparkline values={now.map((day) => day.sales)} color={SERIES[2]} />}
            />
          </>
        )}
        {owner && (
          <Kpi
            label="Profit"
            value={profit && formatRupees(profit.net)}
            icon={TrendingUp}
            color={SERIES[1]}
            change={profit && profitBefore && [profit.net, profitBefore.net]}
            note="last 30 days"
          />
        )}
        {data?.leads && (
          <Kpi
            label="New leads"
            value={count(data.leads.added)}
            icon={UserPlus}
            color={SERIES[3]}
            change={[data.leads.added, data.leads.addedBefore]}
            note="vs 30 days before"
          />
        )}
      </section>

      <div className="grid items-start gap-5 xl:grid-cols-3">
        {data?.money && (
          <Panel
            title="Revenue trend"
            className="xl:col-span-2"
            link={{ to: `${base}/revenue`, label: 'Open revenue' }}
          >
            <TrendChart
              dates={now.map((day) => day.date)}
              current={now.map((day) => day.amount)}
              previous={before.map((day) => day.amount)}
              format={formatRupees}
            />
          </Panel>
        )}
        <Attention workspace={workspace} userSub={userSub} />
      </div>

      <div className="grid items-start gap-5 xl:grid-cols-3">
        {data?.leads && (
          <Panel title="Lead pipeline" link={{ to: `${base}/leads`, label: 'Open leads' }}>
            <Donut
              parts={data.leads.stages.map((stage) => ({ name: stage.name, value: stage.count }))}
              format={count}
              caption="leads"
              empty="Upload or add leads to see where they stand."
            />
          </Panel>
        )}
        {data?.money && (
          <Panel title="Revenue by service">
            <Donut
              parts={data.money.byService.map((share) => ({
                name: share.name,
                value: share.amount,
              }))}
              format={compactRupees}
              caption="30 days"
              empty="No confirmed sale in the last 30 days."
            />
          </Panel>
        )}
        {can(workspace, 'LEADS_VIEW_ALL') && (
          <OwnerSummary tenantId={tenantId} userSub={userSub} />
        )}
      </div>

      <div className="grid items-start gap-5 xl:grid-cols-3">
        {data?.leads && (
          <Panel title="Calling activity" className="xl:col-span-2">
            <Heatmap today={data.today} days={data.calls} />
          </Panel>
        )}
        {data?.recent && <Recent recent={data.recent} />}
      </div>
    </div>
  );
}

const ACTIVITY: Record<string, string> = {
  CALL: 'called',
  PAYMENT: 'recorded a payment from',
  NOTE: 'noted on',
  ASSIGNED: 'assigned',
};

function Recent({ recent }: { recent: NonNullable<Dashboard['recent']> }) {
  return (
    <Panel title="Recent activity">
      {recent.length === 0 ? (
        <Empty>Calls and payments appear here as they happen.</Empty>
      ) : (
        <ul className="space-y-3">
          {recent.map((item, index) => (
            <li key={`${item.at}-${index}`} className="flex gap-3 text-sm">
              <span
                aria-hidden="true"
                className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-secondary text-xs font-semibold text-secondary-foreground"
              >
                {(item.by ?? '?').charAt(0).toUpperCase()}
              </span>
              <span className="min-w-0">
                <span className="font-medium">{item.by ?? 'System'}</span>{' '}
                {ACTIVITY[item.type] ?? 'updated'} {item.phone}
                <span className="block text-xs text-muted-foreground">
                  {item.text && `${item.text} · `}
                  {new Date(item.at).toLocaleString('en-IN', {
                    day: 'numeric',
                    month: 'short',
                    hour: 'numeric',
                    minute: '2-digit',
                  })}
                </span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}

interface Alert {
  icon: LucideIcon;
  tone: string;
  title: string;
  detail: string;
  to: string;
}

/** What is waiting on this person, most costly to leave first. */
function Attention({
  workspace,
  userSub,
}: {
  workspace: WorkspaceSummary;
  userSub: string | undefined;
}) {
  const tenantId = workspace.tenantId;
  const base = `/workspaces/${tenantId}`;
  const owner = workspace.role === 'OWNER';
  const live = { refetchInterval: LIVE_MS };
  const payments = useQuery({
    ...paymentsQueryOptions(userSub, tenantId),
    ...live,
    enabled: owner && Boolean(userSub),
  }).data;
  const owed = useQuery({
    ...owedQueryOptions(userSub, tenantId),
    ...live,
    enabled: owner && Boolean(userSub),
  }).data;
  const jobs = useQuery({
    ...jobsQueryOptions(userSub, tenantId),
    ...live,
    enabled: can(workspace, 'TASKS_ASSIGN') && Boolean(userSub),
  }).data;
  const team = useQuery({
    ...teamProgressQueryOptions(userSub, tenantId, ''),
    enabled: can(workspace, 'LEADS_VIEW_ALL') && Boolean(userSub),
  }).data;

  const alerts: Alert[] = [];
  const add = (show: boolean, alert: Alert) => show && alerts.push(alert);
  const waiting = payments?.waiting ?? [];
  add(waiting.length > 0, {
    icon: Wallet,
    tone: 'bg-red-100 text-red-700',
    title: `${waiting.length} payment(s) to confirm`,
    detail: formatRupees(waiting.reduce((total, payment) => total + payment.amount, 0)),
    to: `${base}/sales`,
  });
  const toGive =
    jobs?.flatMap((job) => job.steps).filter((step) => step.state === 'WAITING').length ?? 0;
  add(toGive > 0, {
    icon: PackageOpen,
    tone: 'bg-amber-100 text-amber-800',
    title: `${toGive} delivery step(s) to assign`,
    detail: 'Paid work that nobody has yet',
    to: `${base}/sales`,
  });
  const overdue = team?.employees.reduce((total, row) => total + (row.overdue ?? 0), 0) ?? 0;
  add(overdue > 0, {
    icon: AlarmClock,
    tone: 'bg-amber-100 text-amber-800',
    title: `${overdue} overdue follow-up(s)`,
    detail: 'Leads waiting for a call',
    to: `${base}/progress`,
  });
  add((owed?.approvals.length ?? 0) > 0, {
    icon: BadgeCheck,
    tone: 'bg-sky-100 text-sky-700',
    title: `${owed?.approvals.length} task incentive(s) to approve`,
    detail: 'Finished tasks',
    to: `${base}/incentives`,
  });
  add((owed?.due.length ?? 0) > 0, {
    icon: Gift,
    tone: 'bg-indigo-100 text-indigo-700',
    title: `${formatRupees(owed?.due.reduce((total, row) => total + row.amount, 0) ?? 0)} incentive due`,
    detail: `To ${owed?.due.length} employee(s)`,
    to: `${base}/incentives`,
  });

  return (
    <Panel title="Needs your attention">
      {alerts.length === 0 ? (
        <p className="flex items-center gap-2 rounded-lg bg-green-50 p-4 text-sm text-green-800">
          <CheckCircle2 className="h-5 w-5" aria-hidden="true" />
          All caught up.
        </p>
      ) : (
        <ul className="space-y-2">
          {alerts.map((alert) => (
            <li key={alert.title}>
              <Link
                to={alert.to}
                className="flex items-center gap-3 rounded-lg border p-3 transition-colors hover:bg-secondary/60"
              >
                <span
                  className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-lg ${alert.tone}`}
                >
                  <alert.icon className="h-4 w-4" aria-hidden="true" />
                </span>
                <span>
                  <span className="block text-sm font-semibold">{alert.title}</span>
                  <span className="block text-xs text-muted-foreground">{alert.detail}</span>
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
