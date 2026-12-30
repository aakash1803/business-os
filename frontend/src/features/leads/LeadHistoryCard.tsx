import { useQuery } from '@tanstack/react-query';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  formatOutcome,
  leadHistoryQueryOptions,
  type LeadHistory,
} from '@/features/leads/lead-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { getErrorMessage } from '@/lib/errors';

/** A customer's lead status and history. Shows nothing for a customer who is not a lead. */
export function LeadHistoryCard({
  tenantId,
  customerId,
  userSub,
}: {
  tenantId: string;
  customerId: string;
  userSub: string | undefined;
}) {
  const query = useQuery(leadHistoryQueryOptions(userSub, tenantId, customerId));

  if (query.isError) {
    return (
      <p role="alert" className="text-sm text-destructive">
        {getErrorMessage(query.error, 'Unable to load the lead history.')}
      </p>
    );
  }
  const lead = query.data?.lead;
  if (!lead) {
    return null;
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Lead history</CardTitle>
        <p className="text-sm text-muted-foreground">
          Status: {lead.status.name} · Assigned to: {lead.assignedTo ?? 'no one yet'}
        </p>
      </CardHeader>
      <CardContent>
        <ul className="divide-y">
          {query.data?.history.map((entry, index) => (
            <li key={`${entry.at}-${index}`} className="py-2.5 text-sm">
              <span className="block font-medium">{describe(entry)}</span>
              <span className="block text-xs text-muted-foreground">
                {new Date(entry.at).toLocaleString('en-IN', {
                  dateStyle: 'medium',
                  timeStyle: 'short',
                })}
                {entry.by && ` · by ${entry.by}`}
              </span>
              {entry.note && <span className="mt-1 block whitespace-pre-wrap">{entry.note}</span>}
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  );
}

function describe(entry: LeadHistory['history'][number]): string {
  switch (entry.type) {
    case 'CALL': {
      const parts = [`Call: ${formatOutcome(entry.outcome ?? 'CONNECTED')}`];
      if (entry.status) {
        parts.push(entry.status.name);
      }
      if (entry.followUpDate) {
        parts.push(`next call ${entry.followUpDate}`);
      }
      return parts.join(' · ');
    }
    case 'PAYMENT':
      return `Payment recorded: ${formatRupees(entry.amount ?? 0)}`;
    case 'NOTE':
      return 'Note';
    case 'ACTION':
      // The action's name is the text shown under this line.
      return 'Action';
    case 'NEEDS_REVIEW':
      return 'Sent to the owner after repeated unanswered calls';
    case 'ASSIGNED':
      return `Assigned to ${entry.employee ?? 'an employee'}`;
    case 'UNASSIGNED':
      return 'Returned to unassigned';
    default:
      return 'Added as a lead';
  }
}
