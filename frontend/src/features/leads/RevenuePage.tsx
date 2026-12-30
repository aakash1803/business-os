import { useQuery } from '@tanstack/react-query';
import { IndianRupee, Receipt, TrendingUp } from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { PageHero } from '@/components/layout/PageHero';
import { StatTile } from '@/components/ui/stat-tile';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { formatClockTime } from '@/features/attendance/attendance-api';
import { DateInput, OwnerOnly } from '@/features/leads/ProgressPages';
import { revenueQueryOptions } from '@/features/leads/revenue-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { RevenueChart } from '@/features/leads/RevenueChart';
import { getErrorMessage } from '@/lib/errors';

/** Daily revenue and who paid. Owner only. */
export function RevenuePage() {
  return (
    <OwnerOnly allow="REVENUE_VIEW">
      {(tenantId, userSub) => <RevenueView tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function RevenueView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [params, setParams] = useSearchParams();
  const date = params.get('date') ?? '';
  const query = useQuery(revenueQueryOptions(userSub, tenantId, date));
  const data = query.data;

  return (
    <div className="space-y-6">
      <PageHero
        title="Revenue"
        subtitle="What clients have paid, once you have confirmed it."
        action={
          <div className="self-start rounded-xl bg-card p-1.5 text-foreground sm:self-auto">
            <DateInput
              value={date || data?.date || ''}
              max={data?.today}
              onChange={(next) => setParams(next ? { date: next } : {}, { replace: true })}
            />
          </div>
        }
      />
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-3">
        <StatTile
          label={data && data.date !== data.today ? 'That day' : 'Today'}
          value={data && formatRupees(data.day.total)}
          icon={IndianRupee}
          tone="green"
        />
        <StatTile label="Payments" value={data?.payments.length} icon={Receipt} tone="indigo" />
        <div className="col-span-2 lg:col-span-1">
          <StatTile
            label="Average payment"
            value={
              data &&
              formatRupees(
                data.payments.length ? Math.round(data.day.total / data.payments.length) : 0,
              )
            }
            icon={TrendingUp}
            tone="sky"
          />
        </div>
      </div>
      {query.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load revenue.')}
        </p>
      )}
      {!data && !query.isError && (
        <p role="status" className="text-sm text-muted-foreground">
          Loading revenue...
        </p>
      )}
      {data && (
        <>
          <RevenueChart revenue={data} />
          <Card>
            <CardHeader>
              <CardTitle className="text-lg">Payments</CardTitle>
              <CardDescription>
                {formatRupees(data.day.total)} from {data.payments.length} on {data.date}
              </CardDescription>
            </CardHeader>
            <CardContent>
              {data.payments.length === 0 ? (
                <p className="text-sm text-muted-foreground">No payments on this day.</p>
              ) : (
                <ul className="divide-y">
                  {data.payments.map((payment) => (
                    <li
                      key={`${payment.leadId}-${payment.at}`}
                      className="flex items-center justify-between gap-3 py-3 text-sm"
                    >
                      <span>
                        <Link
                          to={`/workspaces/${tenantId}/leads/${payment.leadId}`}
                          className="block font-medium text-primary underline-offset-4 hover:underline"
                        >
                          {payment.phone}
                        </Link>
                        <span className="text-muted-foreground">
                          {formatClockTime(payment.at, data.timezone)}
                          {payment.recordedBy && ` · ${payment.recordedBy}`}
                        </span>
                      </span>
                      <span className="rounded-full bg-green-100 px-3 py-1 font-semibold tabular-nums text-green-800">
                        {formatRupees(payment.amount)}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </>
      )}
    </div>
  );
}
