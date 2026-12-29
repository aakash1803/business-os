import { useState } from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { formatRupees, type Revenue, type RevenuePeriod } from '@/features/leads/revenue-api';
import { cn } from '@/lib/utils';

type PeriodKey = 'day' | 'week' | 'month' | 'year';

/** Four totals; the chosen one is drawn below. */
export function RevenueChart({ revenue }: { revenue: Revenue }) {
  const [period, setPeriod] = useState<PeriodKey>('day');
  const isToday = revenue.date === revenue.today;
  const titles: Record<PeriodKey, string> = {
    day: isToday ? 'Today' : 'This day',
    week: isToday ? 'This week' : 'That week',
    month: isToday ? 'This month' : 'That month',
    year: isToday ? 'This year' : 'That year',
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Revenue</CardTitle>
      </CardHeader>
      <CardContent className="@container space-y-4">
        <div className="grid grid-cols-2 gap-2 @2xl:grid-cols-4" role="group" aria-label="Period">
          {(Object.keys(titles) as PeriodKey[]).map((key) => (
            <button
              key={key}
              type="button"
              aria-pressed={period === key}
              onClick={() => setPeriod(key)}
              className={cn(
                'rounded-lg border p-3 text-left transition-colors',
                period === key ? 'border-primary bg-secondary' : 'hover:bg-secondary/50',
              )}
            >
              <span className="block text-sm text-muted-foreground">{titles[key]}</span>
              <span className="block text-xl font-semibold">
                {formatRupees(revenue[key].total)}
              </span>
            </button>
          ))}
        </div>
        <Bars key={period} title={titles[period]} period={revenue[period]} />
      </CardContent>
    </Card>
  );
}

/** One series, so one colour and no legend. Point at or tap a bar to read it. */
function Bars({ title, period }: { title: string; period: RevenuePeriod }) {
  const [active, setActive] = useState<number | null>(null);
  const max = Math.max(...period.points.map((point) => point.amount), 0);
  const shown = active === null ? null : period.points[active];
  // Every label would collide on a phone once there are more than a few.
  const every = Math.ceil(period.points.length / 7);

  if (max === 0) {
    return <p className="text-sm text-muted-foreground">No payments in this period.</p>;
  }

  return (
    <div className="space-y-2">
      <p className="text-sm text-muted-foreground" aria-live="polite">
        {shown
          ? `${shown.label}: ${formatRupees(shown.amount)}`
          : `Highest bar: ${formatRupees(max)}`}
      </p>
      <div
        className="flex h-44 items-stretch gap-0.5 border-b bg-[linear-gradient(to_bottom,var(--border)_1px,transparent_1px)] bg-size-[100%_25%]"
        onPointerLeave={() => setActive(null)}
      >
        {period.points.map((point, index) => (
          <button
            key={point.label}
            type="button"
            aria-label={`${point.label}: ${formatRupees(point.amount)}`}
            onPointerEnter={() => setActive(index)}
            onFocus={() => setActive(index)}
            onClick={() => setActive(index)}
            className="flex min-w-0 flex-1 items-end justify-center"
          >
            <span
              className={cn(
                'w-full max-w-8 rounded-t-md bg-linear-to-t from-indigo-500 to-primary transition-opacity',
                active !== null && active !== index && 'opacity-50',
              )}
              style={{
                height: `${(point.amount / max) * 100}%`,
                minHeight: point.amount > 0 ? 2 : 0,
              }}
            />
          </button>
        ))}
      </div>
      <div className="flex gap-0.5 text-xs text-muted-foreground" aria-hidden="true">
        {period.points.map((point, index) => (
          <span key={point.label} className="min-w-0 flex-1 whitespace-nowrap text-center">
            {index % every === 0 ? point.label : ''}
          </span>
        ))}
      </div>
      <details className="text-sm">
        <summary className="cursor-pointer text-muted-foreground">{title} as a table</summary>
        <table className="mt-2 w-full max-w-xs">
          <tbody className="divide-y">
            {period.points
              .filter((point) => point.amount > 0)
              .map((point) => (
                <tr key={point.label}>
                  <th className="py-1 text-left font-normal">{point.label}</th>
                  <td className="py-1 text-right tabular-nums">{formatRupees(point.amount)}</td>
                </tr>
              ))}
          </tbody>
        </table>
      </details>
    </div>
  );
}
