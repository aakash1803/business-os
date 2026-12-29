import type { LucideIcon } from 'lucide-react';
import { Card, CardContent } from '@/components/ui/card';
import { cn } from '@/lib/utils';

const TONES = {
  sky: 'bg-sky-100 text-sky-700',
  indigo: 'bg-indigo-100 text-indigo-700',
  amber: 'bg-amber-100 text-amber-800',
  green: 'bg-green-100 text-green-700',
  red: 'bg-red-100 text-red-700',
};

/** One headline number. With {@code onClick} it is also a button, pressed when selected. */
export function StatTile({
  label,
  value,
  icon: Icon,
  tone,
  onClick,
  selected,
}: {
  label: string;
  value: string | number | undefined;
  icon: LucideIcon;
  tone: keyof typeof TONES;
  onClick?: () => void;
  selected?: boolean;
}) {
  const card = (
    <Card className={cn('h-full transition-shadow hover:shadow-md', selected && 'border-primary')}>
      <CardContent className="space-y-3 p-4">
        <span className={cn('flex h-10 w-10 items-center justify-center rounded-xl', TONES[tone])}>
          <Icon className="h-5 w-5" aria-hidden="true" />
        </span>
        <span className="block">
          <span className="block text-2xl font-semibold tracking-tight">{value ?? '—'}</span>
          <span className="block text-sm text-muted-foreground">{label}</span>
        </span>
      </CardContent>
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
