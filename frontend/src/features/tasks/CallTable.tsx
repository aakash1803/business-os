import { Fragment, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Copy } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import {
  addLeadNote,
  formatOutcome,
  leadKeys,
  logLeadAction,
  type TodayList,
} from '@/features/leads/lead-api';
import { LeadHistoryCard } from '@/features/leads/LeadHistoryCard';
import { StatusBadge } from '@/features/leads/StatusBadge';
import { myPayLinkQueryOptions, payLink } from '@/features/paypage/paypage-api';
import {
  myTasksQueryOptions,
  planMessageUrl,
  type TaskAction,
} from '@/features/tasks/task-api';
import { getErrorMessage } from '@/lib/errors';

const KIND_LABELS = { FOLLOW_UP: 'Follow-up', CARRIED: 'From before', NEW: 'New', AD: 'Ad' };
const SEND_PLAN: TaskAction = { name: 'Send plan', behaviour: 'SEND_PLAN' };

/** Today's numbers, with what was last said and what can be done for each. */
export function CallTable({
  tenantId,
  userSub,
  items,
}: {
  tenantId: string;
  userSub: string | undefined;
  items: TodayList['items'];
}) {
  const queryClient = useQueryClient();
  const [open, setOpen] = useState('');
  const token = useQuery(myPayLinkQueryOptions(userSub, tenantId)).data?.token;
  const tasks = useQuery(myTasksQueryOptions(userSub, tenantId, '')).data?.tasks ?? [];
  // The actions of today's calling tasks, or just sending the plan when there are none.
  const fromTasks = new Map(
    tasks
      .filter((task) => task.kind === 'LEAD_CALLING' && task.status !== 'CANCELLED')
      .flatMap((task) => task.actions)
      .map((action) => [action.name, action]),
  );
  const actions = fromTasks.size > 0 ? [...fromTasks.values()] : [SEND_PLAN];
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) });
  const log = useMutation({
    mutationFn: ({ leadId, name }: { leadId: string; name: string }) =>
      logLeadAction(tenantId, leadId, name),
    onSuccess: refresh,
  });

  return (
    <div className="space-y-2 overflow-x-auto">
      {log.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(log.error, 'Unable to record this action.')}
        </p>
      )}
      <table className="w-full text-left text-sm">
        <thead className="text-muted-foreground">
          <tr>
            <th className="py-2 pr-4 font-medium">Number</th>
            <th className="py-2 pr-4 font-medium">Lead status</th>
            <th className="py-2 pr-4 font-medium">Last call</th>
            <th className="py-2 pr-4 font-medium">Notes</th>
            <th className="py-2 pr-4 font-medium">Action</th>
            <th className="py-2 font-medium">Details</th>
          </tr>
        </thead>
        <tbody className="divide-y">
          {items.map(({ lead, kind, lastOutcome, lastNote }) => {
            const blocked = lead.status.category === 'DO_NOT_CONTACT';
            return (
              <Fragment key={lead.id}>
                <tr>
                  <td className="whitespace-nowrap py-3 pr-4">
                    <span className="flex items-center gap-1">
                      {blocked ? (
                        <span className="text-base font-semibold">{lead.phone}</span>
                      ) : (
                        <a href={`tel:${lead.phone}`} className="text-base font-semibold">
                          {lead.phone}
                        </a>
                      )}
                      <Button
                        type="button"
                        size="icon"
                        variant="ghost"
                        aria-label={`Copy ${lead.phone}`}
                        onClick={() => void navigator.clipboard.writeText(lead.phone)}
                      >
                        <Copy className="h-4 w-4" aria-hidden="true" />
                      </Button>
                    </span>
                  </td>
                  <td className="py-3 pr-4">
                    <span className="flex flex-wrap gap-2">
                      {/* Left out when the status already says the same. */}
                      {KIND_LABELS[kind] !== lead.status.name && (
                        <Badge variant="secondary">{KIND_LABELS[kind]}</Badge>
                      )}
                      <StatusBadge status={lead.status} />
                    </span>
                  </td>
                  <td className="py-3 pr-4 text-muted-foreground">
                    {lastOutcome ? formatOutcome(lastOutcome) : 'Not called yet'}
                  </td>
                  <td className="max-w-xs py-3 pr-4">
                    {lastNote && <span className="block truncate">{lastNote}</span>}
                    <button
                      type="button"
                      aria-expanded={open === lead.id}
                      onClick={() => setOpen(open === lead.id ? '' : lead.id)}
                      className="font-medium text-primary underline-offset-4 hover:underline"
                    >
                      {open === lead.id ? 'Close notes' : 'Notes'}
                    </button>
                  </td>
                  <td className="py-3 pr-4">
                    <span className="flex flex-wrap gap-2">
                      {!blocked &&
                        actions.map((action) => {
                          const record = () => log.mutate({ leadId: lead.id, name: action.name });
                          if (action.behaviour === 'TAKE_PAYMENT') {
                            return (
                              <Link
                                key={action.name}
                                to={`/workspaces/${tenantId}/leads/${lead.id}?pay=1`}
                                className={buttonVariants({ size: 'sm', variant: 'outline' })}
                              >
                                {action.name}
                              </Link>
                            );
                          }
                          return action.behaviour === 'SEND_PLAN' && token ? (
                            <a
                              key={action.name}
                              href={planMessageUrl(payLink(token), lead.phone)}
                              target="_blank"
                              rel="noreferrer"
                              className={buttonVariants({ size: 'sm', variant: 'outline' })}
                              onClick={record}
                            >
                              {action.name}
                            </a>
                          ) : (
                            <Button
                              key={action.name}
                              type="button"
                              size="sm"
                              variant="outline"
                              disabled={action.behaviour === 'SEND_PLAN' || log.isPending}
                              title={
                                action.behaviour === 'SEND_PLAN'
                                  ? 'You have no pay link yet'
                                  : undefined
                              }
                              onClick={record}
                            >
                              {action.name}
                            </Button>
                          );
                        })}
                    </span>
                  </td>
                  <td className="whitespace-nowrap py-3">
                    <Link
                      to={`/workspaces/${tenantId}/leads/${lead.id}`}
                      className="font-medium text-primary underline-offset-4 hover:underline"
                    >
                      Record call
                    </Link>
                  </td>
                </tr>
                {open === lead.id && (
                  <tr>
                    <td colSpan={6} className="bg-secondary/40 p-3">
                      <AddNote tenantId={tenantId} leadId={lead.id} onAdded={refresh} />
                      <LeadHistoryCard
                        tenantId={tenantId}
                        customerId={lead.customerId}
                        userSub={userSub}
                      />
                    </td>
                  </tr>
                )}
              </Fragment>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

function AddNote({
  tenantId,
  leadId,
  onAdded,
}: {
  tenantId: string;
  leadId: string;
  onAdded: () => unknown;
}) {
  const [text, setText] = useState('');
  const add = useMutation({
    mutationFn: () => addLeadNote(tenantId, leadId, text.trim()),
    onSuccess: () => {
      setText('');
      return onAdded();
    },
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (text.trim() && !add.isPending) {
      add.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="mb-3 flex gap-2">
      <input
        aria-label="New note"
        placeholder="Add a note without recording a call"
        maxLength={2000}
        value={text}
        onChange={(event) => setText(event.target.value)}
        className="h-9 min-w-0 flex-1 rounded-md border border-input bg-background px-3 text-sm"
      />
      <Button type="submit" size="sm" disabled={!text.trim() || add.isPending}>
        Add note
      </Button>
      {add.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(add.error, 'Unable to add this note.')}
        </p>
      )}
    </form>
  );
}
