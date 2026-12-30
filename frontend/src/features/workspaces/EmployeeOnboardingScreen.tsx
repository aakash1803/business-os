import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { EmployeeDetailsFields } from '@/features/workspaces/EmployeeDetailsFields';
import { onboardingStatusQueryOptions } from '@/features/workspaces/onboarding-query';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { getErrorMessage } from '@/lib/errors';
import { ndaFileUrl, signNda, uploadAadhaar } from '@/services/onboarding-service';
import { completeEmployeeOnboarding } from '@/services/workspace-service';
import type { CompleteOnboardingRequest, WorkspaceSummary } from '@/types/workspace';

const INPUT =
  'flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring';

/**
 * Shown to an employee, in place of the app, until they have given their details and Aadhaar copy
 * and signed the NDA.
 */
export function EmployeeOnboardingScreen({
  business,
  others,
}: {
  business: WorkspaceSummary;
  others: readonly WorkspaceSummary[];
}) {
  const { user, logout } = useAuth();
  const queryClient = useQueryClient();
  const statusQuery = useQuery(onboardingStatusQueryOptions(user?.sub, business.tenantId));
  const status = statusQuery.data;

  // Each step is saved on its own; finishing the last one opens the business.
  const next = () =>
    Promise.all([
      queryClient.invalidateQueries({
        queryKey: onboardingStatusQueryOptions(user?.sub, business.tenantId).queryKey,
      }),
      queryClient.invalidateQueries({ queryKey: workspacesQueryOptions(user?.sub).queryKey }),
    ]);

  const step = !status ? null : !status.detailsDone ? 1 : !status.aadhaarDone ? 2 : 3;
  const steps = status?.nda ? 3 : 2;

  return (
    <main className="flex min-h-screen items-center justify-center bg-background px-4 py-10 text-foreground">
      <Card className="w-full max-w-2xl">
        <CardHeader className="space-y-1.5">
          <CardTitle className="text-xl">
            {step === 2 ? 'Upload your Aadhaar' : step === 3 ? 'Sign the NDA' : 'Complete your details'}
          </CardTitle>
          <CardDescription>
            {step ? `Step ${step} of ${steps}. ` : ''}Required before you can use {business.name}.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {statusQuery.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(statusQuery.error, 'Unable to load your joining steps.')}
            </p>
          ) : step === null ? (
            <p role="status" className="text-sm text-muted-foreground">
              Loading...
            </p>
          ) : step === 1 ? (
            <DetailsStep tenantId={business.tenantId} onDone={next} />
          ) : step === 2 ? (
            <AadhaarStep tenantId={business.tenantId} onDone={next} />
          ) : status?.nda && !status.nda.signed ? (
            // A new key for a new version clears the agreement given for the old one.
            <NdaStep
              key={status.nda.versionId}
              tenantId={business.tenantId}
              versionId={status.nda.versionId}
              onDone={next}
            />
          ) : (
            <p role="status" className="text-sm text-muted-foreground">
              Everything is in. Reload the page to continue.
            </p>
          )}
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

function DetailsStep({ tenantId, onDone }: { tenantId: string; onDone: () => unknown }) {
  const { user } = useAuth();
  const [values, setValues] = useState<CompleteOnboardingRequest>(() => {
    const [firstName = '', ...rest] = (user?.name ?? '').trim().split(/\s+/);
    return {
      firstName,
      lastName: rest.join(' '),
      address: '',
      block: '',
      city: '',
      state: '',
      pincode: '',
      phone: '',
    };
  });
  const submission = useMutation({
    mutationFn: () => completeEmployeeOnboarding(tenantId, values),
    onSuccess: onDone,
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!submission.isPending) {
      submission.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="grid grid-cols-1 gap-4 sm:grid-cols-2">
      <EmployeeDetailsFields values={values} onChange={setValues} />
      {submission.isError && (
        <p role="alert" className="text-sm text-destructive sm:col-span-2">
          {getErrorMessage(submission.error, 'Unable to save your details. Please try again.')}
        </p>
      )}
      <Button type="submit" className="sm:col-span-2" disabled={submission.isPending}>
        {submission.isPending ? 'Saving...' : 'Save and continue'}
      </Button>
    </form>
  );
}

function AadhaarStep({ tenantId, onDone }: { tenantId: string; onDone: () => unknown }) {
  const [file, setFile] = useState<File | null>(null);
  const submission = useMutation({
    mutationFn: (chosen: File) => uploadAadhaar(tenantId, chosen),
    onSuccess: onDone,
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (file && !submission.isPending) {
      submission.mutate(file);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-3">
      <p className="text-sm text-muted-foreground">
        Upload the masked copy, which shows only the last four digits. Use a PDF without a password,
        or a photo, up to 5 MB. Only the business owner can see it.
      </p>
      <input
        type="file"
        aria-label="Masked Aadhaar copy"
        accept="application/pdf,image/jpeg,image/png"
        onChange={(event) => {
          submission.reset();
          setFile(event.target.files?.[0] ?? null);
        }}
        className="block w-full text-sm"
      />
      {submission.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(submission.error, 'Unable to upload the file. Please try again.')}
        </p>
      )}
      <Button type="submit" className="w-full" disabled={!file || submission.isPending}>
        {submission.isPending ? 'Uploading...' : 'Upload and continue'}
      </Button>
    </form>
  );
}

function NdaStep({
  tenantId,
  versionId,
  onDone,
}: {
  tenantId: string;
  versionId: string;
  onDone: () => unknown;
}) {
  const [typedName, setTypedName] = useState('');
  const [agreed, setAgreed] = useState(false);
  const submission = useMutation({
    mutationFn: () => signNda(tenantId, versionId, typedName.trim()),
    // Also after a failure: the owner may have uploaded a new version meanwhile.
    onSettled: onDone,
  });
  const ready = agreed && typedName.trim() !== '';

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !submission.isPending) {
      submission.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-3">
      <a
        href={ndaFileUrl(tenantId)}
        target="_blank"
        rel="noreferrer"
        className="inline-block text-sm font-medium text-primary underline underline-offset-4"
      >
        Read the NDA (PDF)
      </a>
      <label className="flex items-start gap-2 text-sm">
        <input
          type="checkbox"
          className="mt-0.5"
          checked={agreed}
          onChange={(event) => setAgreed(event.target.checked)}
        />
        I have read the NDA and agree to it.
      </label>
      <label className="block space-y-1.5 text-sm font-medium">
        Type your full name to sign
        <input
          value={typedName}
          maxLength={200}
          autoComplete="name"
          onChange={(event) => setTypedName(event.target.value)}
          className={INPUT}
        />
      </label>
      <p className="text-xs text-muted-foreground">
        Your name, the time and your network address are recorded.
      </p>
      {submission.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(submission.error, 'Unable to sign. Please try again.')}
        </p>
      )}
      <Button type="submit" className="w-full" disabled={!ready || submission.isPending}>
        {submission.isPending ? 'Signing...' : 'Sign and finish'}
      </Button>
    </form>
  );
}
