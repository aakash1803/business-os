import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCircle2, Lock } from 'lucide-react';
import { useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { ProgressBar } from '@/features/leads/ProgressBar';
import { myTrainingQueryOptions, trainingKeys } from '@/features/training/training-query';
import { getErrorMessage } from '@/lib/errors';
import { markTrainingDone, trainingFileUrl } from '@/services/training-service';
import type { TrainingStep } from '@/types/training';

export function MyTrainingPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading training..."
      errorTitle="Unable to load training"
    >
      {(context, { userSub }) => (
        <MyTrainingView key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
      )}
    </TenantWorkspaceBoundary>
  );
}

function MyTrainingView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const query = useQuery(myTrainingQueryOptions(userSub, tenantId));
  const data = query.data;
  const done = useMutation({
    mutationFn: (itemId: string) => markTrainingDone(tenantId, itemId),
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: trainingKeys.all(userSub, tenantId) }),
  });

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <h1 className="text-2xl font-bold tracking-tight text-slate-900">Training</h1>
      {query.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load your training.')}
        </p>
      ) : !data ? (
        <p role="status" className="text-sm text-muted-foreground">
          Loading...
        </p>
      ) : data.total === 0 ? (
        <p className="text-sm text-muted-foreground">There is no training for you yet.</p>
      ) : (
        <>
          <div className="space-y-1.5">
            <p className="text-sm text-muted-foreground">
              {data.done} of {data.total} done, {data.total - data.done} remaining
            </p>
            <ProgressBar done={data.done} total={data.total} label="Training done" />
          </div>
          {done.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(done.error, 'Unable to mark this done.')}
            </p>
          )}
          <ol className="space-y-2">
            {data.steps.map((step) => (
              <li key={step.itemId}>
                <Step
                  tenantId={tenantId}
                  step={step}
                  busy={done.isPending}
                  onDone={() => done.mutate(step.itemId)}
                />
              </li>
            ))}
          </ol>
        </>
      )}
    </div>
  );
}

function Step({
  tenantId,
  step,
  busy,
  onDone,
}: {
  tenantId: string;
  step: TrainingStep;
  busy: boolean;
  onDone: () => void;
}) {
  const reachable = step.open || step.completedAt !== null;
  return (
    <Card>
      <CardContent className="flex flex-wrap items-center justify-between gap-3 pt-6">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-semibold">{step.title}</span>
            <Badge variant="secondary">{step.roleName}</Badge>
            {step.required && <Badge variant="outline">Required</Badge>}
          </div>
          {reachable ? (
            <a
              href={step.url ?? trainingFileUrl(tenantId, step.itemId)}
              target="_blank"
              rel="noreferrer"
              className="text-sm font-medium text-primary underline underline-offset-4"
            >
              {step.url ? 'Open link' : `Open ${step.fileName}`}
            </a>
          ) : (
            <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
              <Lock className="h-3.5 w-3.5" aria-hidden="true" />
              Finish the earlier items first
            </p>
          )}
        </div>
        {step.completedAt ? (
          <span className="flex items-center gap-1.5 text-sm font-medium text-emerald-700">
            <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
            Done
          </span>
        ) : (
          <Button type="button" size="sm" disabled={!step.open || busy} onClick={onDone}>
            Mark done
          </Button>
        )}
      </CardContent>
    </Card>
  );
}
