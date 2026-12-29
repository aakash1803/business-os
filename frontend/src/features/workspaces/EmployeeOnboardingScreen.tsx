import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { EmployeeDetailsFields } from '@/features/workspaces/EmployeeDetailsFields';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { getErrorMessage } from '@/lib/errors';
import { completeEmployeeOnboarding } from '@/services/workspace-service';
import type { CompleteOnboardingRequest, WorkspaceSummary } from '@/types/workspace';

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
            <EmployeeDetailsFields values={values} onChange={setValues} />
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
