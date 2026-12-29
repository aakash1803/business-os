import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  leadLimitsQueryOptions,
  updateLeadLimits,
  type LeadLimits,
} from '@/features/leads/lead-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 w-24 rounded-md border border-input bg-background px-3 text-sm';

/** How many leads each employee gets a day: one number for all, with exceptions. */
export function LeadLimitsCard({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const limits = useQuery(leadLimitsQueryOptions(userSub, tenantId)).data;

  return (
    <Card>
      <CardHeader className="space-y-1.5">
        <CardTitle className="text-lg">Leads per day</CardTitle>
        <CardDescription>
          The most each employee gets when lists are generated.
        </CardDescription>
      </CardHeader>
      <CardContent>
        {limits ? (
          <LimitsForm tenantId={tenantId} userSub={userSub} initial={limits} />
        ) : (
          <p className="text-sm text-muted-foreground">Loading...</p>
        )}
      </CardContent>
    </Card>
  );
}

function LimitsForm({
  tenantId,
  userSub,
  initial,
}: {
  tenantId: string;
  userSub: string | undefined;
  initial: LeadLimits;
}) {
  const queryClient = useQueryClient();
  const [everyone, setEveryone] = useState(String(initial.defaultLimit));
  // An empty box means "same as everyone".
  const [own, setOwn] = useState<Record<string, string>>(() =>
    Object.fromEntries(
      initial.employees.map((item) => [item.membershipId, String(item.limit ?? '')]),
    ),
  );

  const save = useMutation({
    mutationFn: () =>
      updateLeadLimits(tenantId, {
        defaultLimit: Number(everyone),
        employees: initial.employees.map((item) => ({
          ...item,
          limit: own[item.membershipId] ? Number(own[item.membershipId]) : null,
        })),
      }),
    onSuccess: (saved) =>
      queryClient.setQueryData(leadLimitsQueryOptions(userSub, tenantId).queryKey, saved),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (everyone !== '' && !save.isPending) {
      save.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-3">
      <label className="flex items-center justify-between gap-3 text-sm font-medium">
        Everyone
        <input
          type="number"
          min={0}
          max={500}
          required
          value={everyone}
          onChange={(event) => {
            save.reset();
            setEveryone(event.target.value);
          }}
          className={INPUT}
        />
      </label>
      {initial.employees.map((item) => (
        <label
          key={item.membershipId}
          className="flex items-center justify-between gap-3 border-t pt-3 text-sm"
        >
          {item.name}
          <input
            type="number"
            min={0}
            max={500}
            placeholder={everyone}
            value={own[item.membershipId] ?? ''}
            onChange={(event) => {
              save.reset();
              setOwn((current) => ({ ...current, [item.membershipId]: event.target.value }));
            }}
            className={INPUT}
          />
        </label>
      ))}
      {save.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(save.error, 'Unable to save.')}
        </p>
      )}
      <div className="flex items-center justify-end gap-3">
        {save.isSuccess && (
          <span role="status" className="text-sm text-emerald-700">
            Saved.
          </span>
        )}
        <Button type="submit" size="sm" disabled={save.isPending}>
          Save
        </Button>
      </div>
    </form>
  );
}
