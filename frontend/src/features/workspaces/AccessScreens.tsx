import { useState, type FormEvent, type ReactNode } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { activateSubscription } from '@/services/workspace-service';
import type { WorkspaceSummary } from '@/types/workspace';

function GateScreen({
  title,
  description,
  others,
  wide = false,
  children,
}: {
  title: string;
  description: string;
  others: readonly WorkspaceSummary[];
  wide?: boolean;
  children?: ReactNode;
}) {
  const { user, logout } = useAuth();

  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-10 text-foreground">
      <Card className={cn('w-full text-center', wide ? 'max-w-3xl' : 'max-w-lg')}>
        <CardHeader className="space-y-1.5">
          <CardTitle className="text-xl">{title}</CardTitle>
          <CardDescription>{description}</CardDescription>
        </CardHeader>
        <CardContent className="space-y-3">
          {children}
          {others.map((other) => (
            <Link
              key={other.tenantId}
              to={`/workspaces/${other.tenantId}`}
              className="block text-sm font-medium text-primary underline-offset-4 hover:underline"
            >
              Go to {other.name}
            </Link>
          ))}
          <Button type="button" variant="ghost" size="sm" onClick={() => void logout()}>
            Log out
          </Button>
          <p className="text-xs text-muted-foreground">Signed in as {user?.email}</p>
        </CardContent>
      </Card>
    </main>
  );
}

// Display only until a payment provider is connected.
const PLANS = [
  { name: 'Monthly', price: '₹3,000', period: 'per month', note: 'Pay month by month' },
  { name: '6 months', price: '₹16,000', period: 'per 6 months', note: 'Save ₹2,000' },
  { name: 'Yearly', price: '₹29,000', period: 'per year', note: 'Save ₹7,000', highlight: true },
];

/** Plans and referral code, for an existing business or for one about to be created. */
export function AccessPage({
  business,
  others,
}: {
  business?: WorkspaceSummary;
  others: readonly WorkspaceSummary[];
}) {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [code, setCode] = useState('');

  const activation = useMutation({
    mutationFn: activateSubscription,
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: workspacesQueryOptions(user?.sub).queryKey }),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (code.trim()) {
      activation.mutate({ referralCode: code.trim(), tenantId: business?.tenantId });
    }
  }

  return (
    <GateScreen
      title={business ? `Activate ${business.name}` : 'Get access'}
      description={
        business
          ? 'This business does not have an active subscription.'
          : 'Choose a plan or enter a referral code to create your business.'
      }
      others={others}
      wide
    >
      <ul className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        {PLANS.map((plan) => (
          <li
            key={plan.name}
            className={cn(
              'flex flex-col items-center gap-2 rounded-xl border p-4',
              plan.highlight && 'border-primary bg-primary/5 ring-1 ring-primary',
            )}
          >
            <span className="text-sm font-medium">{plan.name}</span>
            <span className="text-2xl font-semibold tracking-tight">{plan.price}</span>
            <span className="text-xs text-muted-foreground">{plan.period}</span>
            <span className="text-xs font-medium text-primary">{plan.note}</span>
            <Button
              type="button"
              className="mt-1 w-full"
              variant={plan.highlight ? 'default' : 'outline'}
              disabled
            >
              Pay {plan.price}
            </Button>
          </li>
        ))}
      </ul>
      <p className="text-xs text-muted-foreground">Online payment is coming soon.</p>
      <div className="flex items-center gap-3 py-1 text-xs font-medium text-muted-foreground">
        <span className="h-px flex-1 bg-border" />
        OR
        <span className="h-px flex-1 bg-border" />
      </div>
      <p className="text-sm font-medium">Have a referral code?</p>
      {activation.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(activation.error, 'Unable to activate. Please try again.')}
        </p>
      )}
      <form onSubmit={handleSubmit} className="flex gap-2">
        <input
          aria-label="Referral code"
          placeholder="Referral code"
          value={code}
          maxLength={64}
          onChange={(event) => setCode(event.target.value)}
          className="h-10 w-full rounded-md border border-input bg-background px-3 text-sm uppercase placeholder:normal-case focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        />
        <Button type="submit" disabled={activation.isPending || !code.trim()}>
          Apply code
        </Button>
      </form>
    </GateScreen>
  );
}

export function RenewalNeededScreen({
  business,
  others,
}: {
  business: WorkspaceSummary;
  others: readonly WorkspaceSummary[];
}) {
  return (
    <GateScreen
      title={business.name}
      description="This business is not active. Ask your owner to renew its subscription."
      others={others}
    />
  );
}
