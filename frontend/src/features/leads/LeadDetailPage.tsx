import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, MessageCircle, Phone } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import {
  formatLeadStatus,
  leadKeys,
  leadQueryOptions,
  recordCall,
  type CallOutcome,
  type LeadStatus,
} from '@/features/leads/lead-api';
import { LeadHistoryCard } from '@/features/leads/LeadHistoryCard';
import { getErrorMessage } from '@/lib/errors';

const OUTCOMES: CallOutcome[] = [
  'CONNECTED',
  'NO_ANSWER',
  'BUSY',
  'SWITCHED_OFF',
  'WRONG_NUMBER',
];
const CONNECTED_STATUSES: LeadStatus[] = [
  'INTERESTED',
  'FOLLOW_UP',
  'CONVERTED',
  'NOT_INTERESTED',
  'DO_NOT_CONTACT',
];
const INPUT = 'w-full rounded-md border border-input bg-background px-3 text-sm';

/** One lead: call it, record what happened, and see everything that happened before. */
export function LeadDetailPage() {
  const { tenantId, leadId = '' } = useParams<{ tenantId: string; leadId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading lead..."
      errorTitle="Unable to load this lead"
    >
      {(context, { userSub }) => (
        <LeadView
          key={leadId}
          tenantId={context.tenantId}
          leadId={leadId}
          userSub={userSub}
          isOwner={context.role === 'OWNER'}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

function LeadView({
  tenantId,
  leadId,
  userSub,
  isOwner,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
  isOwner: boolean;
}) {
  const query = useQuery(leadQueryOptions(userSub, tenantId, leadId));
  const lead = query.data;
  const back = isOwner ? 'leads' : 'today';

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link
        to={`/workspaces/${tenantId}/${back}`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        {isOwner ? 'Back to leads' : "Back to today's calls"}
      </Link>

      {query.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load this lead.')}
        </p>
      ) : !lead ? (
        <p role="status" className="text-sm text-muted-foreground">
          Loading lead...
        </p>
      ) : (
        <>
          <Card>
            <CardContent className="space-y-3 pt-6">
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-2xl font-semibold">{lead.phone}</h1>
                <Badge variant="outline">{formatLeadStatus(lead.status)}</Badge>
                {lead.needsReview && <Badge variant="secondary">Needs owner review</Badge>}
              </div>
              <p className="text-sm text-muted-foreground">
                {lead.nextFollowUpDate
                  ? `Next call: ${lead.nextFollowUpDate}`
                  : 'No next call planned'}
                {lead.unansweredAttempts > 0 && ` · Unanswered: ${lead.unansweredAttempts}`}
              </p>
              <div className="flex flex-wrap gap-2">
                <a href={`tel:${lead.phone}`} className={buttonVariants({ size: 'sm' })}>
                  <Phone className="h-4 w-4" aria-hidden="true" />
                  Call
                </a>
                <a
                  href={`https://wa.me/${lead.phone.replace('+', '')}`}
                  target="_blank"
                  rel="noreferrer"
                  className={buttonVariants({ size: 'sm', variant: 'outline' })}
                >
                  <MessageCircle className="h-4 w-4" aria-hidden="true" />
                  WhatsApp
                </a>
                <Link
                  to={`/workspaces/${tenantId}/customers/${lead.customerId}`}
                  className={buttonVariants({ size: 'sm', variant: 'ghost' })}
                >
                  Customer details
                </Link>
              </div>
            </CardContent>
          </Card>
          <CallForm tenantId={tenantId} leadId={leadId} userSub={userSub} />
          <LeadHistoryCard tenantId={tenantId} customerId={lead.customerId} userSub={userSub} />
        </>
      )}
    </div>
  );
}

function CallForm({
  tenantId,
  leadId,
  userSub,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
}) {
  const queryClient = useQueryClient();
  const [outcome, setOutcome] = useState<CallOutcome | ''>('');
  const [status, setStatus] = useState<LeadStatus | ''>('');
  const [followUpDate, setFollowUpDate] = useState('');
  const [note, setNote] = useState('');

  const connected = outcome === 'CONNECTED';
  const needsDate = connected && (status === 'INTERESTED' || status === 'FOLLOW_UP');
  const mayRetry = outcome === 'NO_ANSWER' || outcome === 'BUSY' || outcome === 'SWITCHED_OFF';
  const ready = Boolean(outcome) && (!connected || status) && (!needsDate || followUpDate);
  // The server has the final say, using the business's own date.
  const tomorrow = new Date(Date.now() + 86_400_000).toLocaleDateString('en-CA');

  const save = useMutation({
    mutationFn: () =>
      recordCall(tenantId, leadId, {
        outcome: outcome as CallOutcome,
        status: connected ? (status as LeadStatus) : null,
        followUpDate: (needsDate || mayRetry) && followUpDate ? followUpDate : null,
        note: note.trim() || null,
      }),
    onSuccess: () => {
      setOutcome('');
      setStatus('');
      setFollowUpDate('');
      setNote('');
      return queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) });
    },
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !save.isPending) {
      save.mutate();
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Record this call</CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={handleSubmit} className="space-y-3">
          <div className="flex flex-wrap gap-2" role="group" aria-label="Outcome">
            {OUTCOMES.map((option) => (
              <Button
                key={option}
                type="button"
                size="sm"
                variant={outcome === option ? 'default' : 'outline'}
                aria-pressed={outcome === option}
                onClick={() => {
                  save.reset();
                  setOutcome(option);
                }}
              >
                {formatLeadStatus(option)}
              </Button>
            ))}
          </div>
          {connected && (
            <label className="block space-y-1.5 text-sm font-medium">
              Status
              <select
                value={status}
                onChange={(event) => setStatus(event.target.value as LeadStatus)}
                className={`${INPUT} h-9`}
              >
                <option value="">Choose...</option>
                {CONNECTED_STATUSES.map((option) => (
                  <option key={option} value={option}>
                    {formatLeadStatus(option)}
                  </option>
                ))}
              </select>
            </label>
          )}
          {(needsDate || mayRetry) && (
            <label className="block space-y-1.5 text-sm font-medium">
              {needsDate ? 'Follow-up date' : 'Call again on (tomorrow if left empty)'}
              <input
                type="date"
                min={tomorrow}
                value={followUpDate}
                onChange={(event) => setFollowUpDate(event.target.value)}
                className={`${INPUT} h-9`}
              />
            </label>
          )}
          <label className="block space-y-1.5 text-sm font-medium">
            Note
            <textarea
              rows={3}
              maxLength={2000}
              value={note}
              onChange={(event) => setNote(event.target.value)}
              className={`${INPUT} py-2`}
            />
          </label>
          {save.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(save.error, 'Unable to save this call.')}
            </p>
          )}
          {save.isSuccess && (
            <p role="status" className="text-sm text-emerald-700">
              Call saved.
            </p>
          )}
          <Button type="submit" className="w-full" disabled={!ready || save.isPending}>
            {save.isPending ? 'Saving...' : 'Save call'}
          </Button>
        </form>
      </CardContent>
    </Card>
  );
}
