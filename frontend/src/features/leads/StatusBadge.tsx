import { Badge } from '@/components/ui/badge';
import { formatLeadStatus, type LeadStatus } from '@/features/leads/lead-api';
import { cn } from '@/lib/utils';

/** One colour per status, the same on every screen. The words still say which it is. */
const COLOURS: Record<LeadStatus, string> = {
  NEW: 'bg-sky-100 text-sky-800',
  INTERESTED: 'bg-violet-100 text-violet-800',
  FOLLOW_UP: 'bg-amber-100 text-amber-900',
  READY_FOR_PAYMENT: 'bg-teal-100 text-teal-800',
  CONVERTED: 'bg-green-100 text-green-800',
  NOT_INTERESTED: 'bg-slate-100 text-slate-700',
  DO_NOT_CONTACT: 'bg-red-100 text-red-800',
  INVALID: 'bg-red-100 text-red-800',
};

export function StatusBadge({ status }: { status: LeadStatus }) {
  return (
    <Badge variant="outline" className={cn('border-transparent', COLOURS[status])}>
      {formatLeadStatus(status)}
    </Badge>
  );
}
