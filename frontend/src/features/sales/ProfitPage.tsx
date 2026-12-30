import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { formatRupees } from '@/features/leads/revenue-api';
import { profitQueryOptions, type Profit, type Totals } from '@/features/sales/money-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';
const COLUMNS: [keyof Totals, string][] = [
  ['revenue', 'Revenue'],
  ['gst', 'GST'],
  ['costs', 'Costs'],
  ['incentives', 'Incentives'],
  ['profit', 'Profit'],
];

export function ProfitPage() {
  return (
    <OwnerOnly>
      {(tenantId, userSub) => <ProfitView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function ProfitView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const query = useQuery(profitQueryOptions(userSub, tenantId, from, to));
  const data = query.data;

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Profit</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Confirmed payments only. Actual spend entered on a sale replaces the planned cost.
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-3 text-sm">
        <label className="flex items-center gap-2">
          From
          <input
            type="date"
            value={from || (data?.from ?? '')}
            onChange={(event) => setFrom(event.target.value)}
            className={INPUT}
          />
        </label>
        <label className="flex items-center gap-2">
          To
          <input
            type="date"
            value={to || (data?.to ?? '')}
            onChange={(event) => setTo(event.target.value)}
            className={INPUT}
          />
        </label>
      </div>
      {query.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load the profit.')}
        </p>
      )}
      {data && <Report data={data} />}
    </div>
  );
}

function Report({ data }: { data: Profit }) {
  return (
    <>
      <dl className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">
        {COLUMNS.slice(0, 4).map(([key, label]) => (
          <Figure key={key} label={label} amount={data.totals[key]} />
        ))}
        <Figure label="Task incentives" amount={data.taskIncentives} />
        <Figure label="Profit" amount={data.net} />
      </dl>
      {data.withoutPlan > 0 && (
        <p className="text-sm text-amber-700">
          {data.withoutPlan} payment(s) had no plan, so no GST or cost is counted for them.
        </p>
      )}
      <Breakdown title="By service" rows={data.byService} />
      <Breakdown title="By employee" rows={data.byEmployee} />
    </>
  );
}

function Figure({ label, amount }: { label: string; amount: number }) {
  return (
    <div className="rounded-lg border px-4 py-3">
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className={`text-lg font-semibold ${amount < 0 ? 'text-destructive' : ''}`}>
        {formatRupees(amount)}
      </dd>
    </div>
  );
}

function Breakdown({ title, rows }: { title: string; rows: Profit['byService'] }) {
  if (rows.length === 0) {
    return null;
  }
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">{title}</CardTitle>
      </CardHeader>
      <CardContent className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="text-left text-muted-foreground">
              <th className="py-2 font-medium">Name</th>
              <th className="py-2 text-right font-medium">Sales</th>
              {COLUMNS.map(([key, label]) => (
                <th key={key} className="py-2 text-right font-medium">
                  {label}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.name} className="border-t">
                <td className="py-2">{row.name}</td>
                <td className="py-2 text-right">{row.totals.sales}</td>
                {COLUMNS.map(([key]) => (
                  <td key={key} className="py-2 text-right">
                    {formatRupees(row.totals[key])}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </CardContent>
    </Card>
  );
}
