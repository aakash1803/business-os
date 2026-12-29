import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import { completeEmployeeOnboarding } from '@/services/workspace-service';
import type { CompleteOnboardingRequest, WorkspaceSummary } from '@/types/workspace';

const FIELDS: readonly {
  key: keyof CompleteOnboardingRequest;
  label: string;
  maxLength: number;
  autoComplete: string;
  wide?: boolean;
  pattern?: string;
  title?: string;
}[] = [
  { key: 'firstName', label: 'Name', maxLength: 100, autoComplete: 'given-name' },
  { key: 'lastName', label: 'Surname', maxLength: 100, autoComplete: 'family-name' },
  { key: 'address', label: 'Address', maxLength: 255, autoComplete: 'street-address', wide: true },
  { key: 'city', label: 'City', maxLength: 100, autoComplete: 'address-level2' },
  { key: 'state', label: 'State', maxLength: 100, autoComplete: 'address-level1' },
  {
    key: 'phone',
    label: 'Phone number',
    maxLength: 10,
    autoComplete: 'tel-national',
    wide: true,
    pattern: '[6-9][0-9]{9}',
    title: 'Enter a 10-digit mobile number',
  },
];

/** Shown to an employee, in place of the app, until they have given their details. */
export function EmployeeOnboardingScreen({
  business,
  others,
}: {
  business: WorkspaceSummary;
  others: readonly WorkspaceSummary[];
}) {
  const { user, logout } = useAuth();
  const queryClient = useQueryClient();
  const [values, setValues] = useState<CompleteOnboardingRequest>(() => {
    const [firstName = '', ...rest] = (user?.name ?? '').trim().split(/\s+/);
    return { firstName, lastName: rest.join(' '), address: '', city: '', state: '', phone: '' };
  });

  const submission = useMutation({
    mutationFn: () => completeEmployeeOnboarding(business.tenantId, values),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: workspacesQueryOptions(user?.sub).queryKey }),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!submission.isPending) {
      submission.mutate();
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-10 text-foreground">
      <Card className="w-full max-w-2xl">
        <CardHeader className="space-y-1.5">
          <CardTitle className="text-xl">Complete your details</CardTitle>
          <CardDescription>Required before you can use {business.name}.</CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {submission.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(submission.error, 'Unable to save your details. Please try again.')}
            </p>
          )}
          <form onSubmit={handleSubmit} className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            {FIELDS.map((field) => (
              <div key={field.key} className={cn('space-y-1.5', field.wide && 'sm:col-span-2')}>
                <label htmlFor={`employee-${field.key}`} className="text-sm font-medium">
                  {field.label}
                </label>
                <input
                  id={`employee-${field.key}`}
                  name={field.key}
                  required
                  maxLength={field.maxLength}
                  pattern={field.pattern}
                  title={field.title}
                  autoComplete={field.autoComplete}
                  value={values[field.key]}
                  onChange={(event) =>
                    setValues((prev) => ({ ...prev, [field.key]: event.target.value }))
                  }
                  className="flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                />
              </div>
            ))}
            <Button type="submit" className="sm:col-span-2" disabled={submission.isPending}>
              {submission.isPending ? 'Saving...' : 'Finish onboarding'}
            </Button>
          </form>
          <div className="space-y-2 text-center">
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
          </div>
        </CardContent>
      </Card>
    </main>
  );
}
