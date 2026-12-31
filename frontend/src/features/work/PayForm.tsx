import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { leadKeys } from '@/features/leads/lead-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { salesKeys } from '@/features/sales/sales-api';
import { boardKeys, payWork } from '@/features/work/board-api';
import { workKeys } from '@/features/work/work-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-10 w-full rounded-md border border-input bg-background px-3 text-sm';

/** Records and counts the money for one piece of work, at the price it was really sold for. */
export function PayForm({
  tenantId,
  userSub,
  workId,
  agreed,
}: {
  tenantId: string;
  userSub: string | undefined;
  workId: string;
  agreed: number | null;
}) {
  const queryClient = useQueryClient();
  const [amount, setAmount] = useState(agreed === null ? '' : String(agreed));
  const [reference, setReference] = useState('');
  const pay = useMutation({
    mutationFn: () => payWork(tenantId, workId, Number(amount), reference.trim()),
    onSettled: () =>
      Promise.all(
        [boardKeys, leadKeys, workKeys, salesKeys].map((keys) =>
          queryClient.invalidateQueries({ queryKey: keys.all(userSub, tenantId) }),
        ),
      ),
  });
  const ready = Number(amount) >= 1 && reference.trim() !== '';

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (
      ready &&
      !pay.isPending &&
      window.confirm(`Has ${formatRupees(Number(amount))} reached the business?`)
    ) {
      pay.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-2 text-slate-900">
      <div className="grid gap-2 sm:grid-cols-[10rem_1fr_auto] sm:items-end">
        <label className="space-y-1 text-sm font-medium">
          Amount received (₹)
          <input
            type="number"
            min="1"
            step="0.01"
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
            className={INPUT}
          />
        </label>
        <label className="space-y-1 text-sm font-medium">
          UPI reference, or how they paid
          <input
            maxLength={100}
            value={reference}
            onChange={(event) => setReference(event.target.value)}
            className={INPUT}
          />
        </label>
        <Button type="submit" className="h-10" disabled={!ready || pay.isPending}>
          {pay.isPending ? 'Saving...' : 'Mark as paid'}
        </Button>
      </div>
      {pay.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(pay.error, 'Unable to record this payment.')}
        </p>
      )}
    </form>
  );
}
