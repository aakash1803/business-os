import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, MessageCircle, Phone } from 'lucide-react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { myProfileQueryOptions } from '@/features/profile/profile-query';
import {
  formatOutcome,
  leadKeys,
  leadQueryOptions,
  nextPendingLead,
  recordCall,
  recordPayment,
  todayQueryOptions,
  type CallOutcome,
  type LeadStatus,
} from '@/features/leads/lead-api';
import { leadStatusesQueryOptions } from '@/features/leads/lead-status-api';
import { onSaleQueryOptions } from '@/features/sales/sales-api';
import { LeadHistoryCard } from '@/features/leads/LeadHistoryCard';
import { ProgressBar } from '@/features/leads/ProgressBar';
import { StatusBadge } from '@/features/leads/StatusBadge';
import { formatRupees } from '@/features/leads/revenue-api';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

const OUTCOMES: CallOutcome[] = [
  'CONNECTED',
  'NO_ANSWER',
  'BUSY',
  'SWITCHED_OFF',
  'WRONG_NUMBER',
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
  // Only the owner or the person it is assigned to may work a lead.
  const me = useQuery({ ...myProfileQueryOptions(userSub, tenantId), enabled: Boolean(userSub) && !isOwner }).data;
  const workable = isOwner || (me != null && lead?.assignedMembershipId === me.membershipId);
  const doNotContact = lead?.status.category === 'DO_NOT_CONTACT';
  // Where this lead sits in the day's list. Owners have no list of their own.
  const today = useQuery({
    ...todayQueryOptions(userSub, tenantId),
    enabled: Boolean(userSub) && !isOwner,
  }).data;
  const position = today?.items.findIndex((item) => item.lead.id === leadId) ?? -1;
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
          {today && position >= 0 && (
            <div className="space-y-1.5">
              <div className="flex justify-between text-sm text-muted-foreground">
                <span>
                  Lead {position + 1} of {today.total}
                </span>
                <span>{today.done} done</span>
              </div>
              <ProgressBar done={today.done} total={today.total} />
            </div>
          )}
          <Card>
            <CardContent className="space-y-3 pt-6">
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-2xl font-semibold">{lead.phone}</h1>
                <StatusBadge status={lead.status} />
                {lead.needsReview && <Badge variant="secondary">Needs owner review</Badge>}
              </div>
              <p className="text-sm text-muted-foreground">
                {lead.nextFollowUpDate
                  ? `Next call: ${lead.nextFollowUpDate}`
                  : 'No next call planned'}
                {lead.unansweredAttempts > 0 && ` · Unanswered: ${lead.unansweredAttempts}`}
              </p>
              {doNotContact ? (
                <p role="status" className="text-sm font-medium">
                  This person asked not to be contacted.
                </p>
              ) : (
                <div className="grid grid-cols-2 gap-2">
                  <a
                    href={`tel:${lead.phone}`}
                    className={cn(buttonVariants(), 'h-14 text-base')}
                  >
                    <Phone className="h-5 w-5" aria-hidden="true" />
                    Call
                  </a>
                  <a
                    href={`https://wa.me/${lead.phone.replace('+', '')}`}
                    target="_blank"
                    rel="noreferrer"
                    className={cn(buttonVariants({ variant: 'outline' }), 'h-14 text-base')}
                  >
                    <MessageCircle className="h-5 w-5" aria-hidden="true" />
                    WhatsApp
                  </a>
                </div>
              )}
              <Link
                to={`/workspaces/${tenantId}/customers/${lead.customerId}`}
                className="inline-block text-sm font-medium text-primary underline-offset-4 hover:underline"
              >
                Customer details
              </Link>
              {!doNotContact && workable && (
                <Link
                  to={`/workspaces/${tenantId}/leads/${leadId}/work`}
                  className="ml-4 inline-block text-sm font-medium text-primary underline-offset-4 hover:underline"
                >
                  Client work (text and image)
                </Link>
              )}
            </CardContent>
          </Card>
          {!doNotContact && workable && (
            <CallForm
              tenantId={tenantId}
              leadId={leadId}
              userSub={userSub}
              goToNext={position >= 0}
              phase={lead.status}
            />
          )}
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
  goToNext,
  phase,
}: {
  phase: LeadStatus;
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
  /** Open the next lead on today's list after saving. */
  goToNext: boolean;
}) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [outcome, setOutcome] = useState<CallOutcome | ''>('');
  const [statusId, setStatusId] = useState('');
  // New and invalid are set by the app, never chosen after a call.
  const choices = (useQuery(leadStatusesQueryOptions(userSub, tenantId)).data ?? []).filter(
    (option) => !option.retired && option.builtIn !== 'NEW' && option.category !== 'INVALID',
  );
  const status = choices.find((option) => option.id === statusId);
  const [followUpDate, setFollowUpDate] = useState('');
  const [note, setNote] = useState('');

  const connected = outcome === 'CONNECTED';
  const needsDate = connected && status?.category === 'OPEN';
  const mayRetry = outcome === 'NO_ANSWER' || outcome === 'BUSY' || outcome === 'SWITCHED_OFF';
  const ready = Boolean(outcome) && (!connected || status) && (!needsDate || followUpDate);
  const [amount, setAmount] = useState('');
  const [planId, setPlanId] = useState('');
  const onSale = useQuery(onSaleQueryOptions(userSub, tenantId)).data ?? [];
  const plan = onSale.find((option) => option.planId === planId);
  // Also shown when the employee arrived by a "take payment" action.
  const asked = new URLSearchParams(useLocation().search).has('pay');
  const awaitingPayment =
    asked || phase.takesPayment || (connected && Boolean(status?.takesPayment));
  const price = plan ? plan.price : Number(amount);
  // The server has the final say, using the business's own date.
  const tomorrow = new Date(Date.now() + 86_400_000).toLocaleDateString('en-CA');

  const save = useMutation({
    mutationFn: () =>
      recordCall(tenantId, leadId, {
        outcome: outcome as CallOutcome,
        statusId: connected ? statusId : null,
        followUpDate: (needsDate || mayRetry) && followUpDate ? followUpDate : null,
        note: note.trim() || null,
      }),
    onSuccess: afterSave,
  });

  const pay = useMutation({
    mutationFn: () =>
      recordPayment(tenantId, leadId, {
        amount: plan ? null : Number(amount),
        planId: plan?.planId ?? null,
        note: note.trim() || null,
      }),
    onSuccess: afterSave,
  });

  async function afterSave() {
    setAmount('');
    setPlanId('');
    setOutcome('');
    setStatusId('');
    setFollowUpDate('');
    setNote('');
    await queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) });
    if (!goToNext) {
      return;
    }
    // The call is saved; if the list cannot be read, going back to it shows why.
    const list = await queryClient
      .fetchQuery({ ...todayQueryOptions(userSub, tenantId), staleTime: 0 })
      .catch(() => null);
    const next = list ? nextPendingLead(list, leadId) : null;
    navigate(`/workspaces/${tenantId}/${next ? `leads/${next}` : 'today'}`, { replace: true });
    window.scrollTo(0, 0);
  }

  function handlePaid() {
    // Read the money back before it goes to the owner.
    if (window.confirm(`Record ${formatRupees(price)} as paid by this client?`)) {
      pay.mutate();
    }
  }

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
          <div className="grid grid-cols-2 gap-2" role="group" aria-label="Outcome">
            {OUTCOMES.map((option) => (
              <Button
                key={option}
                type="button"
                className="h-12"
                variant={outcome === option ? 'default' : 'outline'}
                aria-pressed={outcome === option}
                onClick={() => {
                  save.reset();
                  setOutcome(option);
                }}
              >
                {formatOutcome(option)}
              </Button>
            ))}
          </div>
          {connected && (
            <label className="block space-y-1.5 text-sm font-medium">
              Status
              <select
                value={statusId}
                onChange={(event) => setStatusId(event.target.value)}
                className={`${INPUT} h-11`}
              >
                <option value="">Choose...</option>
                {choices.map((option) => (
                  <option key={option.id} value={option.id}>
                    {option.name}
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
                className={`${INPUT} h-11`}
              />
            </label>
          )}
          {awaitingPayment && (
            <div className="space-y-2 rounded-lg border border-primary/40 bg-secondary p-3">
              {onSale.length > 0 ? (
                <label className="block space-y-1.5 text-sm font-medium">
                  Plan the client bought
                  <select
                    value={planId}
                    onChange={(event) => setPlanId(event.target.value)}
                    className={`${INPUT} h-11`}
                  >
                    <option value="">Choose...</option>
                    {onSale.map((option) => (
                      <option key={option.planId} value={option.planId}>
                        {option.name} ·{' '}
                        {formatRupees(option.price)}
                      </option>
                    ))}
                  </select>
                  {plan && (
                    <span className="block text-xs font-normal text-muted-foreground">
                      {plan.incentive > 0 && `Your incentive: ${formatRupees(plan.incentive)}. `}
                      {plan.costs
                        .map((cost) => `${cost.name}: ${formatRupees(cost.amount)}`)
                        .join(', ')}
                    </span>
                  )}
                </label>
              ) : (
              <label className="block space-y-1.5 text-sm font-medium">
                  Amount (₹)
                  <input
                    type="number"
                    inputMode="decimal"
                    min="1"
                    step="0.01"
                    value={amount}
                    onChange={(event) => setAmount(event.target.value)}
                    className={`${INPUT} h-11`}
                  />
                </label>
              )}
              <Button
                type="button"
                className="h-12 w-full text-base"
                disabled={!(price >= 1) || pay.isPending || save.isPending}
                onClick={handlePaid}
              >
                {pay.isPending ? 'Saving...' : 'Client paid'}
              </Button>
              {pay.isError && (
                <p role="alert" className="text-sm text-destructive">
                  {getErrorMessage(pay.error, 'Unable to record this payment.')}
                </p>
              )}
            </div>
          )}
          {pay.isSuccess && (
            <p role="status" className="text-sm text-emerald-700">
              Payment recorded. It counts once the owner confirms it.
            </p>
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
          {/* Once it can be pressed, it stays within reach of a thumb, above the bottom menu. */}
          <div className={cn(ready && 'sticky bottom-20 lg:static')}>
            <Button
              type="submit"
              className="h-12 w-full text-base"
              disabled={!ready || save.isPending}
            >
              {save.isPending ? 'Saving...' : goToNext ? 'Save and next' : 'Save call'}
            </Button>
          </div>
        </form>
      </CardContent>
    </Card>
  );
}
