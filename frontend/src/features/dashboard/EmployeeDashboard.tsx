import { useQuery } from '@tanstack/react-query';
import { Gift, Hourglass, PhoneCall, Wallet } from 'lucide-react';
import { Heatmap } from '@/features/dashboard/charts';
import { SERIES } from '@/features/dashboard/colors';
import { dashboardQueryOptions, LIVE_MS } from '@/features/dashboard/dashboard-api';
import { Kpi, Panel } from '@/features/dashboard/widgets';
import { formatRupees } from '@/features/leads/revenue-api';
import { CallsCard } from '@/features/leads/TodayPage';
import { myEarningsQueryOptions } from '@/features/sales/money-api';

/** An employee's own day and earnings. */
export function EmployeeDashboard({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const data = useQuery(dashboardQueryOptions(userSub, tenantId)).data;
  const earned = useQuery({
    ...myEarningsQueryOptions(userSub, tenantId),
    refetchInterval: LIVE_MS,
  }).data;
  const calledToday = data?.calls.find((day) => day.date === data.today)?.count ?? 0;

  return (
    <div className="space-y-5">
      <section aria-label="My numbers" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Kpi
          label="Calls today"
          value={data && String(calledToday)}
          icon={PhoneCall}
          color={SERIES[0]}
          note="recorded by you"
        />
        <Kpi
          label="Earned this month"
          value={earned && formatRupees(earned.month)}
          icon={Gift}
          color={SERIES[1]}
          note="incentives"
        />
        <Kpi
          label="Waiting to be paid"
          value={earned && formatRupees(earned.pending)}
          icon={Hourglass}
          color={SERIES[2]}
          note="pending"
        />
        <Kpi
          label="Paid to you"
          value={earned && formatRupees(earned.paid)}
          icon={Wallet}
          color={SERIES[3]}
          note="so far"
        />
      </section>
      <div className="grid items-start gap-5 xl:grid-cols-2">
        <CallsCard tenantId={tenantId} userSub={userSub} />
        {data && (
          <Panel title="My calling activity">
            <Heatmap today={data.today} days={data.calls} />
          </Panel>
        )}
      </div>
    </div>
  );
}
