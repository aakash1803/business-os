import { Badge } from '@/components/ui/badge';
import type { LeadStatus } from '@/features/leads/lead-api';
import { cn } from '@/lib/utils';

/** One colour per kind of status, the same on every screen. The words say which it is. */
function colour({ category, builtIn, takesPayment }: LeadStatus): string {
  switch (category) {
    case 'OPEN':
      if (builtIn === 'NEW') {
        return 'bg-sky-100 text-sky-800';
      }
      return takesPayment ? 'bg-teal-100 text-teal-800' : 'bg-amber-100 text-amber-900';
    case 'WON':
      return 'bg-green-100 text-green-800';
    case 'LOST':
      return 'bg-slate-100 text-slate-700';
    default:
      return 'bg-red-100 text-red-800';
  }
}

export function StatusBadge({ status }: { status: LeadStatus }) {
  return (
    <Badge variant="outline" className={cn('border-transparent', colour(status))}>
      {status.name}
    </Badge>
  );
}
