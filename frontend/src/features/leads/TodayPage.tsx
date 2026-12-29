import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ChevronRight, Phone } from 'lucide-react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import {
  addAdLead,
  leadKeys,
  todayQueryOptions,
  type TodayList,
  formatLeadStatus,
} from '@/features/leads/lead-api';
import { ProgressBar } from '@/features/leads/ProgressBar';
import { StatusBadge } from '@/features/leads/StatusBadge';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

const KIND_LABELS: Record<TodayList['items'][number]['kind'], string> = {
  FOLLOW_UP: 'Follow-up',
  CARRIED: 'Carried over',
  NEW: 'New',
  AD: 'From ad',
};

/** The card for the day's calls, with progress. One card per kind of task. */
export function CallsCard({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const list = useQuery(todayQueryOptions(userSub, tenantId)).data;
  const total = list?.total ?? 0;
  const done = list?.done ?? 0;
  const percent = total > 0 ? Math.round((done / total) * 100) : 0;
  const followUps =
    list?.items?.filter((item) => item.state === 'PENDING' && item.kind === 'FOLLOW_UP').length ?? 0;

  return (
    <Link to={`/workspaces/${tenantId}/today`} className="block">
      <Card className="transition-shadow hover:shadow-md">
        <CardContent className="flex items-center gap-5 p-5">
          <span
            aria-hidden="true"
            className="flex h-24 w-24 shrink-0 items-center justify-center rounded-full"
            style={{
              background: `conic-gradient(var(--primary) ${percent}%, var(--secondary) 0)`,
            }}
          >
            <span className="flex h-19 w-19 items-center justify-center rounded-full bg-card text-xl font-semibold">
              {percent}%
            </span>
          </span>
          <div className="min-w-0 flex-1 space-y-1">
            <p className="text-sm text-muted-foreground">Today's calls</p>
            <p className="text-xl font-semibold">
              {total > 0 ? `${done} of ${total} done` : 'No list yet.'}
            </p>
            {followUps > 0 && (
              <p className="text-sm text-amber-800">
                {followUps} follow-up{followUps === 1 ? '' : 's'} due
              </p>
            )}
            <p className="text-sm font-medium text-primary">Open your call list</p>
          </div>
          <ChevronRight className="h-5 w-5 shrink-0 text-muted-foreground" aria-hidden="true" />
        </CardContent>
      </Card>
    </Link>
  );
}

export function TodayPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading today's tasks..."
      errorTitle="Unable to load today's tasks"
    >
      {(context, { userSub }) =>
        context.role === 'OWNER' ? (
          <Navigate to={`/workspaces/${context.tenantId}/leads`} replace />
        ) : (
          <TodayView key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

function TodayView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [showDone, setShowDone] = useState(false);
  const query = useQuery(todayQueryOptions(userSub, tenantId));
  const list = query.data;
  const items = list?.items.filter((item) => (item.state === 'DONE') === showDone) ?? [];
  const next = list?.items.find((item) => item.state === 'PENDING');

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader className="space-y-3">
          <div className="space-y-1.5">
            <CardTitle className="text-lg">Today's calls</CardTitle>
            <CardDescription>
              {list ? `${list.done} of ${list.total} done` : 'Loading...'}
            </CardDescription>
          </div>
          {list && list.total > 0 && <ProgressBar done={list.done} total={list.total} />}
          {next && (
            <Link
              to={`/workspaces/${tenantId}/leads/${next.lead.id}`}
              className={cn(buttonVariants(), 'h-12 w-full text-base')}
            >
              <Phone className="h-5 w-5" aria-hidden="true" />
              {list?.done ? 'Continue calling' : 'Start calling'}
            </Link>
          )}
          <Link
            to={`/workspaces/${tenantId}/history`}
            className="block text-sm font-medium text-primary underline-offset-4 hover:underline"
          >
            See past days
          </Link>
          <div className="grid grid-cols-2 gap-2">
            {[false, true].map((done) => (
              <Button
                key={String(done)}
                type="button"
                className="h-10"
                variant={showDone === done ? 'default' : 'outline'}
                aria-pressed={showDone === done}
                onClick={() => setShowDone(done)}
              >
                {done ? 'Done' : 'To call'}
              </Button>
            ))}
          </div>
        </CardHeader>
        <CardContent>
          {query.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(query.error, "Unable to load today's calls.")}
            </p>
          ) : list && items.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              {list.total === 0
                ? 'No calls yet. Your list appears when the owner generates it.'
                : showDone
                  ? 'Nothing done yet.'
                  : 'All calls are done.'}
            </p>
          ) : (
            <ul className="divide-y">
              {items.map(({ lead, kind }) => (
                <li key={lead.id}>
                  <Link
                    to={`/workspaces/${tenantId}/leads/${lead.id}`}
                    className="flex min-h-16 items-center justify-between gap-3 py-3 hover:bg-secondary/40"
                  >
                    <span className="space-y-1.5">
                      <span className="block text-base font-semibold">{lead.phone}</span>
                      <span className="flex flex-wrap gap-2">
                        {/* Left out when the status already says the same. */}
                        {KIND_LABELS[kind] !== formatLeadStatus(lead.status) && (
                          <Badge variant="secondary">{KIND_LABELS[kind]}</Badge>
                        )}
                        <StatusBadge status={lead.status} />
                      </span>
                    </span>
                    <ChevronRight
                      className="h-5 w-5 shrink-0 text-muted-foreground"
                      aria-hidden="true"
                    />
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
      <AdLeadCard tenantId={tenantId} userSub={userSub} />
    </div>
  );
}

function AdLeadCard({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const [phone, setPhone] = useState('');
  const add = useMutation({
    mutationFn: () => addAdLead(tenantId, phone),
    onSuccess: () => {
      setPhone('');
      return queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) });
    },
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (phone.trim() && !add.isPending) {
      add.mutate();
    }
  }

  return (
    <Card>
      <CardContent className="space-y-2 pt-6">
        <form onSubmit={handleSubmit} className="flex flex-wrap items-center gap-2">
          <label htmlFor="ad-lead-phone" className="text-sm font-medium">
            Number from an ad
          </label>
          <input
            id="ad-lead-phone"
            type="tel"
            value={phone}
            onChange={(event) => {
              add.reset();
              setPhone(event.target.value);
            }}
            placeholder="9876543210"
            className="h-9 rounded-md border border-input bg-background px-3 text-sm"
          />
          <Button type="submit" size="sm" disabled={!phone.trim() || add.isPending}>
            Add
          </Button>
        </form>
        {add.isError && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(add.error, 'Unable to add this number.')}
          </p>
        )}
        {add.isSuccess && (
          <p role="status" className="text-sm text-emerald-700">
            Added.
          </p>
        )}
      </CardContent>
    </Card>
  );
}
