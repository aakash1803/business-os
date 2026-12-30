import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  decideIncentive,
  moneyKeys,
  myEarningsQueryOptions,
  owedQueryOptions,
  payIncentives,
  type Earning,
} from '@/features/sales/money-api';
import { getErrorMessage } from '@/lib/errors';

/** The owner sees what to approve and pay; an employee sees what they earned. */
export function IncentivesPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading incentives..."
      errorTitle="Unable to load incentives"
    >
      {(context, { userSub }) => {
        const View = context.role === 'OWNER' ? OwnerView : MyView;
        return (
          <div className="mx-auto max-w-3xl space-y-4">
            <h1 className="text-2xl font-bold tracking-tight text-slate-900">Incentives</h1>
            <View key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
          </div>
        );
      }}
    </TenantWorkspaceBoundary>
  );
}

interface ViewProps {
  tenantId: string;
  userSub: string | undefined;
}

function Failure({ error }: { error: unknown }) {
  return (
    <p role="alert" className="text-sm text-destructive">
      {getErrorMessage(error, 'Unable to load the incentives.')}
    </p>
  );
}

function Earnings({ earnings }: { earnings: Earning[] }) {
  return (
    <ul className="divide-y text-sm">
      {earnings.map((earning) => (
        <li key={earning.id} className="flex flex-wrap justify-between gap-2 py-2">
          <span>
            {earning.source}
            <span className="text-muted-foreground"> · {earning.earnedOn}</span>
          </span>
          <span>
            <span className="font-medium">{formatRupees(earning.amount)}</span>
            <span className="text-muted-foreground">
              {' '}
              · {earning.paidOn ? `Paid ${earning.paidOn}` : 'Pending'}
            </span>
          </span>
        </li>
      ))}
    </ul>
  );
}

function MyView({ tenantId, userSub }: ViewProps) {
  const query = useQuery(myEarningsQueryOptions(userSub, tenantId));
  const data = query.data;
  if (query.isError) {
    return <Failure error={query.error} />;
  }
  if (!data) {
    return null;
  }
  const figures = [
    ['Today', data.today],
    ['This month', data.month],
    ['This year', data.year],
    ['Pending', data.pending],
    ['Paid', data.paid],
  ] as const;

  return (
    <>
      <dl className="grid grid-cols-2 gap-3 md:grid-cols-5">
        {figures.map(([label, amount]) => (
          <div key={label} className="rounded-lg border px-4 py-3">
            <dt className="text-xs text-muted-foreground">{label}</dt>
            <dd className="text-lg font-semibold">{formatRupees(amount)}</dd>
          </div>
        ))}
      </dl>
      {data.earnings.length === 0 ? (
        <p className="text-sm text-muted-foreground">Nothing earned yet.</p>
      ) : (
        <Earnings earnings={data.earnings} />
      )}
    </>
  );
}

function OwnerView({ tenantId, userSub }: ViewProps) {
  const queryClient = useQueryClient();
  const query = useQuery(owedQueryOptions(userSub, tenantId));
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: moneyKeys.all(userSub, tenantId) }),
  });
  const data = query.data;
  const failed = change.error ?? query.error;

  return (
    <>
      {failed != null && <Failure error={failed} />}
      {data && data.approvals.length > 0 && (
        <Card>
          <CardHeader>
            <CardTitle className="text-lg">Finished tasks to approve</CardTitle>
          </CardHeader>
          <CardContent>
            <ul className="divide-y text-sm">
              {data.approvals.map((claim) => (
                <li
                  key={claim.taskId}
                  className="flex flex-wrap items-center justify-between gap-2 py-2"
                >
                  <span>
                    <span className="font-medium">{claim.name}</span> · {claim.title}
                    <span className="text-muted-foreground">
                      {' '}
                      · {claim.date} · {formatRupees(claim.amount)}
                    </span>
                  </span>
                  <span className="flex gap-2">
                    <Button
                      type="button"
                      size="sm"
                      disabled={change.isPending}
                      onClick={() =>
                        change.mutate(() => decideIncentive(tenantId, claim.taskId, 'APPROVED'))
                      }
                    >
                      Approve
                    </Button>
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      disabled={change.isPending}
                      onClick={() => {
                        if (window.confirm(`Pay nothing for "${claim.title}"?`)) {
                          change.mutate(() => decideIncentive(tenantId, claim.taskId, 'DECLINED'));
                        }
                      }}
                    >
                      Decline
                    </Button>
                  </span>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      )}
      {data?.due.length === 0 && (
        <p className="text-sm text-muted-foreground">No incentive is waiting to be paid.</p>
      )}
      {data?.due.map((person) => (
        <Card key={person.membershipId}>
          <CardHeader className="flex-row flex-wrap items-center justify-between gap-2 space-y-0">
            <CardTitle className="text-lg">
              {person.name} · {formatRupees(person.amount)} due
            </CardTitle>
            <Button
              type="button"
              size="sm"
              disabled={change.isPending}
              onClick={() => {
                if (
                  window.confirm(
                    `Have you paid ${person.name} ${formatRupees(person.amount)}? This only records it.`,
                  )
                ) {
                  change.mutate(() =>
                    payIncentives(
                      tenantId,
                      person.membershipId,
                      person.earnings.map((earning) => earning.id),
                    ),
                  );
                }
              }}
            >
              Paid
            </Button>
          </CardHeader>
          <CardContent>
            <Earnings earnings={person.earnings} />
          </CardContent>
        </Card>
      ))}
      {data && data.paid.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm text-muted-foreground">
            Payment history
          </summary>
          <ul className="mt-2 space-y-1 text-sm">
            {data.paid.map((payout, index) => (
              <li key={index}>
                {payout.paidOn} · {payout.name} · {formatRupees(payout.amount)}
              </li>
            ))}
          </ul>
        </details>
      )}
    </>
  );
}
