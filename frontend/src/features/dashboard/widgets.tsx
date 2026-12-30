import type { ReactNode } from 'react';
import type { LucideIcon } from 'lucide-react';
import { ArrowDownRight, ArrowUpRight } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { cn } from '@/lib/utils';

/** A headline number, its recent shape, and how it compares with the period before. */
export function Kpi({
  label,
  value,
  icon: Icon,
  color,
  change,
  note,
  chart,
  onClick,
  selected,
}: {
  label: string;
  value: string | undefined;
  icon: LucideIcon;
  color: string;
  /** This period and the one before, to show the difference. */
  change?: [number, number];
  note: string;
  chart?: ReactNode;
  /** Makes the card a button, shown as pressed when selected. */
  onClick?: () => void;
  selected?: boolean;
}) {
  const [now, before] = change ?? [0, 0];
  const percent = before > 0 ? Math.round(((now - before) / before) * 100) : null;
  const Arrow = now >= before ? ArrowUpRight : ArrowDownRight;

  const card = (
    <Card
      className={cn(
        'h-full overflow-hidden transition-all hover:-translate-y-0.5 hover:shadow-lg',
        selected && 'border-primary ring-1 ring-primary',
      )}
    >
      <CardContent className="space-y-3 p-5">
        <div className="flex items-start justify-between">
          <span
            className="flex h-11 w-11 items-center justify-center rounded-xl text-white shadow-md"
            style={{ background: color }}
          >
            <Icon className="h-5 w-5" aria-hidden="true" />
          </span>
          {chart}
        </div>
        <div>
          <p className="text-sm text-muted-foreground">{label}</p>
          <p className="text-2xl font-bold tracking-tight">{value ?? '—'}</p>
        </div>
      </CardContent>
      <p className="flex items-center justify-between gap-2 border-t bg-muted/50 px-5 py-2 text-xs">
        {change && percent !== null ? (
          <span
            className={cn(
              'flex items-center gap-0.5 font-semibold',
              now >= before ? 'text-green-700' : 'text-red-700',
            )}
          >
            <Arrow className="h-3.5 w-3.5" aria-hidden="true" />
            {Math.abs(percent)}%
          </span>
        ) : (
          <span />
        )}
        <span className="text-muted-foreground">{note}</span>
      </p>
    </Card>
  );
  return onClick ? (
    <button type="button" aria-pressed={selected} onClick={onClick} className="text-left">
      {card}
    </button>
  ) : (
    card
  );
}

export function Panel({
  title,
  link,
  className,
  children,
}: {
  title: string;
  link?: { to: string; label: string };
  className?: string;
  children: ReactNode;
}) {
  return (
    <Card className={className}>
      <CardHeader className="flex-row items-center justify-between space-y-0 p-5 pb-3">
        <CardTitle className="text-base">{title}</CardTitle>
        {link && (
          <Link
            to={link.to}
            className="text-xs font-medium text-primary underline-offset-4 hover:underline"
          >
            {link.label}
          </Link>
        )}
      </CardHeader>
      <CardContent className="p-5 pt-0">{children}</CardContent>
    </Card>
  );
}
