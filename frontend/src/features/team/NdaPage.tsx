import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { onboardingStatusQueryOptions } from '@/features/workspaces/onboarding-query';
import { getErrorMessage } from '@/lib/errors';
import { ndaFileUrl, uploadNda } from '@/services/onboarding-service';

export function NdaPage() {
  return (
    <OwnerOnly>
      {(tenantId, userSub) => <NdaView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function NdaView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const status = useQuery(onboardingStatusQueryOptions(userSub, tenantId));
  const nda = status.data?.nda;
  const [file, setFile] = useState<File | null>(null);

  const save = useMutation({
    mutationFn: (chosen: File) => uploadNda(tenantId, chosen),
    onSuccess: () =>
      queryClient.invalidateQueries({
        queryKey: onboardingStatusQueryOptions(userSub, tenantId).queryKey,
      }),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (
      file &&
      !save.isPending &&
      window.confirm(
        'Every employee will have to sign this before they can use the business again. Upload it?',
      )
    ) {
      save.mutate(file);
    }
  }

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">NDA</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Employees sign the latest version before the business opens to them.
        </p>
      </div>
      <Card>
        <CardContent className="space-y-4 pt-6">
          {status.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(status.error, 'Unable to load the NDA.')}
            </p>
          ) : !status.data ? (
            <p role="status" className="text-sm text-muted-foreground">
              Loading...
            </p>
          ) : nda ? (
            <p className="text-sm">
              Current: version {nda.version},{' '}
              <a
                href={ndaFileUrl(tenantId)}
                target="_blank"
                rel="noreferrer"
                className="font-medium text-primary underline underline-offset-4"
              >
                {nda.fileName}
              </a>
            </p>
          ) : (
            <p className="text-sm text-amber-700">
              No NDA uploaded yet, so employees are not asked to sign one.
            </p>
          )}
          <form onSubmit={handleSubmit} className="space-y-3">
            <input
              type="file"
              aria-label="New NDA (PDF)"
              accept="application/pdf"
              onChange={(event) => {
                save.reset();
                setFile(event.target.files?.[0] ?? null);
              }}
              className="block w-full text-sm"
            />
            {save.isError && (
              <p role="alert" className="text-sm text-destructive">
                {getErrorMessage(save.error, 'Unable to upload the NDA.')}
              </p>
            )}
            {save.isSuccess && (
              <p role="status" className="text-sm text-emerald-700">
                Uploaded.
              </p>
            )}
            <Button type="submit" disabled={!file || save.isPending}>
              {save.isPending ? 'Uploading...' : nda ? 'Upload new version' : 'Upload NDA'}
            </Button>
          </form>
        </CardContent>
      </Card>
    </div>
  );
}
