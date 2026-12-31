import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { leadKeys } from '@/features/leads/lead-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { confirmPayment, salesKeys } from '@/features/sales/sales-api';
import { workKeys } from '@/features/work/work-api';
import { getErrorMessage } from '@/lib/errors';

/** Says the money has arrived. The owner can do the same from Sales. */
export function VerifyPayment({
  tenantId,
  userSub,
  paymentId,
  amount,
}: {
  tenantId: string;
  userSub: string | undefined;
  paymentId: string;
  amount: number;
}) {
  const queryClient = useQueryClient();
  const verify = useMutation({
    mutationFn: () => confirmPayment(tenantId, paymentId),
    // Also after a failure: the owner may have decided it already.
    onSettled: () =>
      Promise.all(
        [workKeys, leadKeys, salesKeys].map((keys) =>
          queryClient.invalidateQueries({ queryKey: keys.all(userSub, tenantId) }),
        ),
      ),
  });

  return (
    <div className="space-y-2">
      <Button
        type="button"
        className="h-12 w-full text-base"
        disabled={verify.isPending}
        onClick={() => {
          if (window.confirm(`Has ${formatRupees(amount)} reached the business?`)) {
            verify.mutate();
          }
        }}
      >
        {verify.isPending ? 'Saving...' : 'Confirm payment'}
      </Button>
      {verify.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(verify.error, 'Unable to confirm this payment.')}
        </p>
      )}
    </div>
  );
}
