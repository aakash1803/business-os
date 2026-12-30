import { useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { recordPayment } from '@/features/leads/lead-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { onSaleQueryOptions } from '@/features/sales/sales-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-11 w-full rounded-md border border-input bg-background px-3 text-sm';

/** What the seller says the client paid. The owner verifies it before it counts. */
export function PaymentReceived({
  tenantId,
  leadId,
  userSub,
  note,
  disabled,
  onPaid,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
  note?: string;
  disabled?: boolean;
  onPaid: () => void | Promise<unknown>;
}) {
  const [planId, setPlanId] = useState('');
  // Empty means the plan's price.
  const [typed, setTyped] = useState('');
  const [reference, setReference] = useState('');
  const onSale = useQuery(onSaleQueryOptions(userSub, tenantId)).data ?? [];
  const plan = onSale.find((option) => option.planId === planId);
  const amount = typed === '' ? (plan?.price ?? 0) : Number(typed);
  const ready = amount >= 1 && reference.trim() !== '' && (onSale.length === 0 || Boolean(plan));

  const pay = useMutation({
    mutationFn: () =>
      recordPayment(tenantId, leadId, {
        amount,
        planId: plan?.planId ?? null,
        note: note?.trim() || null,
        reference: reference.trim(),
      }),
    onSuccess: () => onPaid(),
  });

  function handlePaid() {
    // Read the money back before it goes to the owner.
    if (window.confirm(`Record ${formatRupees(amount)} as received from this client?`)) {
      pay.mutate();
    }
  }

  return (
    <div className="space-y-2">
      {onSale.length > 0 && (
        <label className="block space-y-1.5 text-sm font-medium">
          Plan the client bought
          <select
            value={planId}
            onChange={(event) => setPlanId(event.target.value)}
            className={INPUT}
          >
            <option value="">Choose...</option>
            {onSale.map((option) => (
              <option key={option.planId} value={option.planId}>
                {option.name} · {formatRupees(option.price)}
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
      )}
      <label className="block space-y-1.5 text-sm font-medium">
        Amount received (₹)
        <input
          type="number"
          inputMode="decimal"
          min="1"
          step="0.01"
          value={typed === '' ? (plan?.price ?? '') : typed}
          onChange={(event) => setTyped(event.target.value)}
          className={INPUT}
        />
      </label>
      {plan && amount !== plan.price && (
        <p role="alert" className="text-sm text-amber-700">
          This is not the plan&apos;s price of {formatRupees(plan.price)}. The owner will see the
          difference.
        </p>
      )}
      <label className="block space-y-1.5 text-sm font-medium">
        UPI reference, or how they paid
        <input
          maxLength={100}
          value={reference}
          onChange={(event) => setReference(event.target.value)}
          className={INPUT}
        />
      </label>
      <Button
        type="button"
        className="h-12 w-full text-base"
        disabled={!ready || disabled || pay.isPending}
        onClick={handlePaid}
      >
        {pay.isPending ? 'Saving...' : 'Payment received'}
      </Button>
      {pay.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(pay.error, 'Unable to record this payment.')}
        </p>
      )}
    </div>
  );
}
