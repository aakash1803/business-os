import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowDown, ArrowUp } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import type { LeadStatus, StatusCategory } from '@/features/leads/lead-api';
import {
  addLeadStatus,
  changeLeadStatus,
  leadStatusesQueryOptions,
  moveLeadStatus,
  removeLeadStatus,
} from '@/features/leads/lead-status-api';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

const CATEGORIES: Record<StatusCategory, string> = {
  OPEN: 'Open: still being worked',
  WON: 'Won',
  LOST: 'Lost',
  INVALID: 'Invalid number',
  DO_NOT_CONTACT: 'Do not contact',
};

export function LeadStatusesPage() {
  return (
    <OwnerOnly allow="LEADS_MANAGE">
      {(tenantId, userSub) => (
        <StatusesView key={tenantId} tenantId={tenantId} userSub={userSub} />
      )}
    </OwnerOnly>
  );
}

function StatusesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const options = leadStatusesQueryOptions(userSub, tenantId);
  const query = useQuery(options);
  const shown = (query.data ?? []).filter((status) => !status.retired);
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: options.queryKey }),
  });

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Lead statuses</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Name the steps the way you work. The kind of a status decides what happens: open ones need
          a next call date and stay on daily lists.
        </p>
      </div>
      {(query.isError || change.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(change.error ?? query.error, 'Unable to change the statuses.')}
        </p>
      )}
      <Card>
        <CardContent className="pt-6">
          <ol className="divide-y">
            {shown.map((status, index) => (
              <StatusRow
                // A new key after a rename drops the draft.
                key={`${status.id}-${status.name}`}
                tenantId={tenantId}
                status={status}
                first={index === 0}
                last={index === shown.length - 1}
                busy={change.isPending}
                run={change.mutate}
              />
            ))}
          </ol>
        </CardContent>
      </Card>
      <Card>
        <CardHeader>
          <CardTitle className="text-lg">Add a status</CardTitle>
        </CardHeader>
        <CardContent>
          {/* A new key after each addition empties the form. */}
          <AddStatus
            key={query.data?.length}
            tenantId={tenantId}
            busy={change.isPending}
            run={change.mutate}
          />
        </CardContent>
      </Card>
    </div>
  );
}

function StatusRow({
  tenantId,
  status,
  first,
  last,
  busy,
  run,
}: {
  tenantId: string;
  status: LeadStatus;
  first: boolean;
  last: boolean;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}) {
  const [name, setName] = useState(status.name);
  const renamed = name.trim() !== '' && name.trim() !== status.name;

  return (
    <li className="flex flex-wrap items-center gap-2 py-3">
      <input
        aria-label={`Name of ${status.name}`}
        maxLength={50}
        value={name}
        onChange={(event) => setName(event.target.value)}
        className={INPUT}
      />
      {renamed && (
        <Button
          type="button"
          size="sm"
          disabled={busy}
          onClick={() =>
            run(() =>
              changeLeadStatus(tenantId, status.id, {
                name: name.trim(),
                takesPayment: status.takesPayment,
              }),
            )
          }
        >
          Save
        </Button>
      )}
      <Badge variant="secondary">{CATEGORIES[status.category]}</Badge>
      <div className="ml-auto flex items-center gap-2">
        {status.category === 'OPEN' && (
          <label className="flex items-center gap-1.5 text-xs">
            <input
              type="checkbox"
              checked={status.takesPayment}
              disabled={busy}
              onChange={(event) =>
                run(() =>
                  changeLeadStatus(tenantId, status.id, {
                    name: status.name,
                    takesPayment: event.target.checked,
                  }),
                )
              }
            />
            Takes payment
          </label>
        )}
        <Button
          type="button"
          size="icon"
          variant="ghost"
          aria-label={`Move ${status.name} up`}
          disabled={first || busy}
          onClick={() => run(() => moveLeadStatus(tenantId, status.id, true))}
        >
          <ArrowUp className="h-4 w-4" aria-hidden="true" />
        </Button>
        <Button
          type="button"
          size="icon"
          variant="ghost"
          aria-label={`Move ${status.name} down`}
          disabled={last || busy}
          onClick={() => run(() => moveLeadStatus(tenantId, status.id, false))}
        >
          <ArrowDown className="h-4 w-4" aria-hidden="true" />
        </Button>
        {status.builtIn === null && (
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={busy}
            onClick={() => {
              if (window.confirm(`Remove "${status.name}"? Leads already on it keep it.`)) {
                run(() => removeLeadStatus(tenantId, status.id));
              }
            }}
          >
            Remove
          </Button>
        )}
      </div>
    </li>
  );
}

function AddStatus({
  tenantId,
  busy,
  run,
}: {
  tenantId: string;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}) {
  const [name, setName] = useState('');
  const [category, setCategory] = useState<StatusCategory>('OPEN');
  const [takesPayment, setTakesPayment] = useState(false);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (name.trim() && !busy) {
      run(() =>
        addLeadStatus(tenantId, {
          name: name.trim(),
          category,
          takesPayment: category === 'OPEN' && takesPayment,
        }),
      );
    }
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-wrap items-center gap-2">
      <input
        aria-label="Name of the new status"
        placeholder="For example, Demo sent"
        maxLength={50}
        value={name}
        onChange={(event) => setName(event.target.value)}
        className={INPUT}
      />
      <select
        aria-label="Kind of the new status"
        value={category}
        onChange={(event) => setCategory(event.target.value as StatusCategory)}
        className={INPUT}
      >
        {(['OPEN', 'WON', 'LOST', 'DO_NOT_CONTACT'] as const).map((option) => (
          <option key={option} value={option}>
            {CATEGORIES[option]}
          </option>
        ))}
      </select>
      {category === 'OPEN' && (
        <label className="flex items-center gap-1.5 text-sm">
          <input
            type="checkbox"
            checked={takesPayment}
            onChange={(event) => setTakesPayment(event.target.checked)}
          />
          Takes payment
        </label>
      )}
      <Button type="submit" size="sm" disabled={!name.trim() || busy}>
        Add status
      </Button>
    </form>
  );
}
