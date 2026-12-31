import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  boardKeys,
  boardQueryOptions,
  generateWork,
  STATUS_LABELS,
  workDetailQueryOptions,
  workOptionsQueryOptions,
  unpaidWork,
} from '@/features/work/board-api';
import { PayForm } from '@/features/work/PayForm';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-11 w-full rounded-md border border-input bg-background px-3 text-sm';

/** What the client wants, and the work made from it. */
export function InterestedCard({
  tenantId,
  leadId,
  userSub,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
}) {
  const board = useQuery(boardQueryOptions(userSub, tenantId)).data;
  if (!board) {
    return null;
  }
  const mine = board.cards.filter((card) => card.leadId === leadId);
  const unpaid = unpaidWork(mine, leadId);

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Interested in</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {mine.length > 0 && (
          <ul className="space-y-1 text-sm">
            {mine.map((card) => (
              <li key={card.id}>
                <Link
                  to={`/workspaces/${tenantId}/work/${card.id}`}
                  className="font-medium text-primary underline-offset-4 hover:underline"
                >
                  {card.title}
                </Link>
                <span className="text-muted-foreground">
                  {' '}
                  · {STATUS_LABELS[card.status]} · {card.done}/{card.total} done ·{' '}
                  {card.paid ? 'Paid' : 'Not paid'}
                </span>
              </li>
            ))}
          </ul>
        )}
        {unpaid ? (
          <Unpaid tenantId={tenantId} userSub={userSub} workId={unpaid.id} />
        ) : (
          <Generate tenantId={tenantId} leadId={leadId} userSub={userSub} />
        )}
      </CardContent>
    </Card>
  );
}

function Unpaid({
  tenantId,
  userSub,
  workId,
}: {
  tenantId: string;
  userSub: string | undefined;
  workId: string;
}) {
  const work = useQuery(workDetailQueryOptions(userSub, tenantId, workId)).data;
  if (!work?.canPay || work.paymentWaiting) {
    return null;
  }
  return (
    <div className="space-y-2 rounded-lg border-2 border-yellow-500 bg-yellow-100 p-3">
      <p className="text-sm font-semibold text-yellow-950">The client has not paid yet</p>
      <PayForm
        tenantId={tenantId}
        userSub={userSub}
        workId={workId}
        agreed={work.agreedAmount}
      />
    </div>
  );
}

function Generate({
  tenantId,
  leadId,
  userSub,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
}) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const options = useQuery(workOptionsQueryOptions(userSub, tenantId)).data;
  const [planId, setPlanId] = useState('');
  const [chosen, setChosen] = useState<string[]>([]);
  // Empty means the sum of the prices.
  const [typed, setTyped] = useState('');

  const plan = options?.plans.find((each) => each.planId === planId);
  // What the plan already delivers is not offered again.
  const extras = (options?.services ?? []).filter(
    (service) => !plan || (!service.inEveryPlan && !plan.serviceIds.includes(service.id)),
  );
  const picked = extras.filter((service) => chosen.includes(service.id));
  const total = (plan?.price ?? 0) + picked.reduce((sum, each) => sum + (each.price ?? 0), 0);
  const amount = typed === '' ? total : Number(typed);
  const ready = (Boolean(plan) || picked.length > 0) && amount >= 1;

  const generate = useMutation({
    mutationFn: () =>
      generateWork(tenantId, leadId, {
        planId: plan?.planId ?? null,
        serviceIds: picked.map((service) => service.id),
        amount,
      }),
    onSuccess: async ({ id }) => {
      await queryClient.invalidateQueries({ queryKey: boardKeys.all(userSub, tenantId) });
      navigate(`/workspaces/${tenantId}/work/${id}`);
    },
  });

  if (!options) {
    return null;
  }
  if (options.plans.length === 0 && options.services.length === 0) {
    return (
      <p className="text-sm text-muted-foreground">
        The owner has not added any plans or services yet.
      </p>
    );
  }

  return (
    <div className="space-y-3">
      <label className="block space-y-1.5 text-sm font-medium">
        Plan
        <select value={planId} onChange={(event) => setPlanId(event.target.value)} className={INPUT}>
          <option value="">No plan</option>
          {options.plans.map((each) => (
            <option key={each.planId} value={each.planId}>
              {each.name} · {formatRupees(each.price)}
            </option>
          ))}
        </select>
      </label>
      {extras.length > 0 && (
        <fieldset className="space-y-1.5">
          <legend className="text-sm font-medium">
            {plan ? 'Extra services' : 'Services'}
          </legend>
          {extras.map((service) => (
            <label key={service.id} className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={chosen.includes(service.id)}
                onChange={(event) =>
                  setChosen(
                    event.target.checked
                      ? [...chosen, service.id]
                      : chosen.filter((id) => id !== service.id),
                  )
                }
              />
              {service.name}
              <span className="text-muted-foreground">
                {service.price === null ? 'no price set' : formatRupees(service.price)}
              </span>
            </label>
          ))}
        </fieldset>
      )}
      <label className="block space-y-1.5 text-sm font-medium">
        Agreed price (₹)
        <input
          type="number"
          min="1"
          step="0.01"
          value={typed === '' ? (total || '') : typed}
          onChange={(event) => setTyped(event.target.value)}
          className={INPUT}
        />
      </label>
      <Button
        type="button"
        className="h-12 w-full text-base"
        disabled={!ready || generate.isPending}
        onClick={() => generate.mutate()}
      >
        {generate.isPending ? 'Generating...' : 'Generate work'}
      </Button>
      {generate.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(generate.error, 'Unable to generate the work.')}
        </p>
      )}
    </div>
  );
}
