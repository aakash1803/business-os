import { useId, useState, type ReactNode } from 'react';
import { SERIES } from '@/features/dashboard/colors';
import { cn } from '@/lib/utils';

const shortDate = (date: string) =>
  new Date(`${date}T00:00:00`).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });

const points = (values: number[], max: number) =>
  values.map((value, index) => [
    values.length === 1 ? 50 : (index / (values.length - 1)) * 100,
    100 - (value / max) * 92,
  ]);

const path = (line: number[][]) =>
  line.map(([x, y], index) => `${index ? 'L' : 'M'}${x},${y}`).join(' ');

/** The shape of a number over time, beside its headline. */
export function Sparkline({ values, color }: { values: number[]; color: string }) {
  if (!values.some((value) => value > 0)) {
    return null;
  }
  const line = points(values, Math.max(...values));
  return (
    <svg viewBox="0 0 100 100" preserveAspectRatio="none" className="h-10 w-24" aria-hidden="true">
      <path
        d={path(line)}
        fill="none"
        stroke={color}
        strokeWidth="2"
        strokeLinejoin="round"
        vectorEffect="non-scaling-stroke"
      />
    </svg>
  );
}

/** This period against the one before it, day by day. */
export function TrendChart({
  dates,
  current,
  previous,
  format,
}: {
  dates: string[];
  current: number[];
  previous: number[];
  format: (value: number) => string;
}) {
  const [active, setActive] = useState<number | null>(null);
  const fill = useId();
  const max = Math.max(...current, ...previous);
  if (!(max > 0)) {
    return <Empty>Revenue appears here once you confirm a payment.</Empty>;
  }
  const line = points(current, max);
  const at = active === null ? null : line[active];

  return (
    <div className="space-y-2">
      <div className="flex gap-4 text-xs text-muted-foreground">
        <Key color={SERIES[0]} label="Last 30 days" />
        <Key color={SERIES[1]} label="30 days before" />
      </div>
      <div
        className="relative h-56"
        onPointerLeave={() => setActive(null)}
        onPointerMove={(event) => {
          const box = event.currentTarget.getBoundingClientRect();
          const share = (event.clientX - box.left) / box.width;
          setActive(Math.max(0, Math.min(dates.length - 1, Math.round(share * (dates.length - 1)))));
        }}
      >
        <svg
          viewBox="0 0 100 100"
          preserveAspectRatio="none"
          className="h-full w-full"
          role="img"
          aria-label={`Revenue by day, highest ${format(max)}`}
        >
          <defs>
            <linearGradient id={fill} x1="0" x2="0" y1="0" y2="1">
              <stop offset="0" stopColor={SERIES[0]} stopOpacity="0.25" />
              <stop offset="1" stopColor={SERIES[0]} stopOpacity="0" />
            </linearGradient>
          </defs>
          {[8, 31, 54, 77, 100].map((y) => (
            <line
              key={y}
              x1="0"
              x2="100"
              y1={y}
              y2={y}
              className="stroke-border"
              vectorEffect="non-scaling-stroke"
            />
          ))}
          <path d={`${path(line)} L100,100 L0,100 Z`} fill={`url(#${fill})`} />
          <path
            d={path(points(previous, max))}
            fill="none"
            stroke={SERIES[1]}
            strokeWidth="1.5"
            strokeDasharray="4 4"
            vectorEffect="non-scaling-stroke"
          />
          <path
            d={path(line)}
            fill="none"
            stroke={SERIES[0]}
            strokeWidth="2.5"
            strokeLinejoin="round"
            vectorEffect="non-scaling-stroke"
          />
          {at && (
            <line
              x1={at[0]}
              x2={at[0]}
              y1="0"
              y2="100"
              className="stroke-muted-foreground"
              strokeDasharray="3 3"
              vectorEffect="non-scaling-stroke"
            />
          )}
        </svg>
        <span className="absolute left-0 top-0 text-xs text-muted-foreground">{format(max)}</span>
        {at && active !== null && (
          <>
            <span
              className="absolute h-2.5 w-2.5 -translate-x-1/2 -translate-y-1/2 rounded-full ring-2 ring-card"
              style={{ left: `${at[0]}%`, top: `${at[1]}%`, background: SERIES[0] }}
            />
            <div
              className={cn(
                'pointer-events-none absolute top-6 whitespace-nowrap rounded-lg border bg-card px-3 py-2 text-xs shadow-md',
                at[0] > 60 ? '-translate-x-full -ml-2' : 'ml-2',
              )}
              style={{ left: `${at[0]}%` }}
            >
              <p className="font-semibold">{shortDate(dates[active])}</p>
              <p>{format(current[active])}</p>
              <p className="text-muted-foreground">Before: {format(previous[active])}</p>
            </div>
          </>
        )}
      </div>
      <div className="flex justify-between text-xs text-muted-foreground">
        <span>{shortDate(dates[0])}</span>
        <span>{shortDate(dates[dates.length - 1])}</span>
      </div>
    </div>
  );
}

function Key({ color, label }: { color: string; label: string }) {
  return (
    <span className="flex items-center gap-1.5">
      <span className="h-2 w-2 rounded-sm" style={{ background: color }} />
      {label}
    </span>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return (
    <p className="flex min-h-32 items-center justify-center rounded-lg border border-dashed p-4 text-center text-sm text-muted-foreground">
      {children}
    </p>
  );
}

/** Parts of a whole, named and counted beside the ring. A seventh part onwards is "Other". */
export function Donut({
  parts,
  format,
  caption,
  empty,
}: {
  parts: { name: string; value: number }[];
  format: (value: number) => string;
  caption: string;
  empty: string;
}) {
  const sorted = parts.filter((part) => part.value > 0).sort((a, b) => b.value - a.value);
  const shown =
    sorted.length > SERIES.length
      ? [
          ...sorted.slice(0, SERIES.length - 1),
          {
            name: 'Other',
            value: sorted.slice(SERIES.length - 1).reduce((sum, part) => sum + part.value, 0),
          },
        ]
      : sorted;
  const total = shown.reduce((sum, part) => sum + part.value, 0);
  if (total === 0) {
    return <Empty>{empty}</Empty>;
  }
  // Where each arc starts, out of 100 round the circle.
  const starts = shown.map(
    (_, index) =>
      (shown.slice(0, index).reduce((sum, part) => sum + part.value, 0) / total) * 100,
  );

  return (
    <div className="flex flex-wrap items-center gap-5">
      <div className="relative h-36 w-36 shrink-0">
        <svg viewBox="0 0 42 42" className="h-full w-full -rotate-90" aria-hidden="true">
          {shown.map((part, index) => (
            <circle
              key={part.name}
              cx="21"
              cy="21"
              r="15.915"
              fill="none"
              stroke={SERIES[index]}
              strokeWidth="5"
              strokeDasharray={`${Math.max((part.value / total) * 100 - (shown.length > 1 ? 0.8 : 0), 0.4)} 100`}
              strokeDashoffset={-starts[index]}
            />
          ))}
        </svg>
        <span className="absolute inset-0 flex flex-col items-center justify-center">
          <span className="text-lg font-bold">{format(total)}</span>
          <span className="text-xs text-muted-foreground">{caption}</span>
        </span>
      </div>
      <ul className="min-w-32 flex-1 space-y-1.5 text-sm">
        {shown.map((part, index) => (
          <li key={part.name} className="flex items-center justify-between gap-3">
            <span className="flex min-w-0 items-center gap-2">
              <span
                className="h-2.5 w-2.5 shrink-0 rounded-sm"
                style={{ background: SERIES[index] }}
              />
              <span className="truncate">{part.name}</span>
            </span>
            <span className="font-semibold tabular-nums">{format(part.value)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Half a ring, filled as far as the work is done. */
export function Gauge({ done, total, label }: { done: number; total: number; label: string }) {
  const percent = total > 0 ? Math.round((done / total) * 100) : 0;
  return (
    <div className="relative mx-auto w-52">
      <svg viewBox="0 0 100 54" className="w-full" aria-hidden="true">
        <path
          d="M8,50 A42,42 0 0 1 92,50"
          fill="none"
          className="stroke-secondary"
          strokeWidth="10"
          strokeLinecap="round"
        />
        {percent > 0 && (
          <path
            d="M8,50 A42,42 0 0 1 92,50"
            fill="none"
            stroke={SERIES[0]}
            strokeWidth="10"
            strokeLinecap="round"
            pathLength="100"
            strokeDasharray={`${percent} 100`}
          />
        )}
      </svg>
      <p className="absolute inset-x-0 bottom-0 text-center">
        <span className="block text-2xl font-bold">{percent}%</span>
        <span className="block text-xs text-muted-foreground">{label}</span>
      </p>
    </div>
  );
}

const SHADES = ['#eef2ff', '#c7d2fe', '#818cf8', '#4f46e5', '#3730a3'];
const WEEKS = 12;

/** Twelve weeks of calls, a square a day; darker means more. */
export function Heatmap({
  today,
  days,
}: {
  today: string;
  days: { date: string; count: number }[];
}) {
  const counts = new Map(days.map((day) => [day.date, day.count]));
  const max = Math.max(0, ...days.map((day) => day.count));
  // Counted in UTC so that no date is skipped or repeated by a clock change.
  const end = Date.parse(`${today}T00:00:00Z`);
  const weekday = (new Date(end).getUTCDay() + 6) % 7;
  const start = end - ((WEEKS - 1) * 7 + weekday) * 86_400_000;
  const cells = Array.from({ length: (WEEKS - 1) * 7 + weekday + 1 }, (_, index) => {
    const date = new Date(start + index * 86_400_000).toISOString().slice(0, 10);
    return { date, count: counts.get(date) ?? 0 };
  });
  const total = days.reduce((sum, day) => sum + day.count, 0);

  return (
    <div className="space-y-3">
      <p className="text-sm text-muted-foreground">
        <span className="text-2xl font-bold text-foreground">{total.toLocaleString('en-IN')}</span>{' '}
        calls in 12 weeks
      </p>
      <div className="grid grid-flow-col grid-rows-7 gap-1">
        {cells.map((cell) => (
          <span
            key={cell.date}
            title={`${shortDate(cell.date)}: ${cell.count} calls`}
            className="h-4 rounded-[3px]"
            style={{ background: SHADES[cell.count === 0 ? 0 : Math.ceil((cell.count / max) * 4)] }}
          />
        ))}
      </div>
      <p className="flex items-center gap-1 text-xs text-muted-foreground">
        Less
        {SHADES.map((shade) => (
          <span key={shade} className="h-3 w-3 rounded-[3px]" style={{ background: shade }} />
        ))}
        More
      </p>
    </div>
  );
}
