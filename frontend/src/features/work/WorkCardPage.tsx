import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Check, TriangleAlert } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatRupees } from '@/features/leads/revenue-api';
import { recordSpend } from '@/features/sales/sales-api';
import {
  assignWork,
  boardKeys,
  boardQueryOptions,
  completeService,
  moveWork,
  STATUS_LABELS,
  WORK_STATUSES,
  workDetailQueryOptions,
  type WorkDetail,
  type WorkStatus,
} from '@/features/work/board-api';
import { PayForm } from '@/features/work/PayForm';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-10 w-full rounded-md border border-input bg-background px-3 text-sm';

const when = (instant: string) =>
  new Date(instant).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });

export function WorkCardPage() {
  const { tenantId, workId = '' } = useParams<{ tenantId: string; workId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading work..."
      errorTitle="Unable to load this work"
    >
      {(context, { userSub }) => (
        <WorkView key={workId} tenantId={context.tenantId} workId={workId} userSub={userSub} />
      )}
    </TenantWorkspaceBoundary>
  );
}

function WorkView({
  tenantId,
  workId,
  userSub,
}: {
  tenantId: string;
  workId: string;
  userSub: string | undefined;
}) {
  const queryClient = useQueryClient();
  const query = useQuery(workDetailQueryOptions(userSub, tenantId, workId));
  const people = useQuery(boardQueryOptions(userSub, tenantId)).data?.people ?? [];
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: boardKeys.all(userSub, tenantId) }),
  });
  const work = query.data;
  const failed = change.error ?? query.error;

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <Link
        to={`/workspaces/${tenantId}/work`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to work
      </Link>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to save this.')}
        </p>
      )}
      {!work ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading...
          </p>
        )
      ) : (
        <>
          {!work.card.paid && (
            <div
              role="alert"
              className="space-y-3 rounded-xl border-2 border-yellow-500 bg-yellow-300 p-5 text-yellow-950"
            >
              <p className="flex items-center gap-2 text-xl font-bold">
                <TriangleAlert className="h-7 w-7 shrink-0" aria-hidden="true" />
                The client has not paid yet
              </p>
              {work.paymentWaiting ? (
                <p className="text-sm">A payment was recorded and is waiting to be confirmed.</p>
              ) : work.canPay ? (
                <PayForm
                  tenantId={tenantId}
                  userSub={userSub}
                  workId={workId}
                  agreed={work.agreedAmount}
                />
              ) : (
                <p className="text-sm">
                  The owner, or whoever has this work or lead, can record the payment.
                </p>
              )}
            </div>
          )}

          <Card>
            <CardContent className="space-y-4 pt-6">
              <div>
                <h1 className="text-2xl font-bold tracking-tight text-slate-900">
                  {work.card.title}
                </h1>
                <p className="text-sm text-muted-foreground">
                  {work.card.client} · {work.card.phone}
                  {work.agreedAmount !== null && ` · agreed ${formatRupees(work.agreedAmount)}`}
                </p>
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <label className="space-y-1 text-sm font-medium">
                  Status
                  <select
                    value={work.card.status}
                    disabled={change.isPending}
                    onChange={(event) => {
                      const status = event.target.value as WorkStatus;
                      change.mutate(() => moveWork(tenantId, workId, status));
                    }}
                    className={INPUT}
                  >
                    {WORK_STATUSES.map((status) => (
                      <option key={status} value={status}>
                        {STATUS_LABELS[status]}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="space-y-1 text-sm font-medium">
                  Assigned to
                  <select
                    value={work.card.assigneeId ?? ''}
                    disabled={change.isPending}
                    onChange={(event) => {
                      const member = event.target.value || null;
                      change.mutate(() => assignWork(tenantId, workId, member));
                    }}
                    className={INPUT}
                  >
                    <option value="">Unassigned</option>
                    {people.map((person) => (
                      <option key={person.membershipId} value={person.membershipId}>
                        {person.name}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
              {work.canOpenClient && (
                <Link
                  to={`/workspaces/${tenantId}/leads/${work.card.leadId}/work`}
                  className="inline-block text-sm font-medium text-primary underline-offset-4 hover:underline"
                >
                  Prompts and files
                </Link>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-lg">
                Services · {work.card.done}/{work.card.total} done
              </CardTitle>
            </CardHeader>
            <CardContent>
              <ol className="divide-y rounded-md border">
                {work.services.map((service) => (
                  <li
                    key={service.id}
                    className="flex flex-wrap items-center justify-between gap-2 p-3 text-sm"
                  >
                    <div className="min-w-0">
                      <span className="font-medium">{service.title}</span>
                      {service.details && (
                        <span className="block text-muted-foreground">{service.details}</span>
                      )}
                      {service.completedAt && (
                        <span className="block text-xs text-emerald-700">
                          Done {when(service.completedAt)}
                          {service.completedBy && ` · ${service.completedBy}`}
                        </span>
                      )}
                      {service.type === 'AD_CAMPAIGN' && work.canOpenClient && (
                        <Link
                          to={`/workspaces/${tenantId}/campaigns/${service.id}`}
                          className="block text-primary underline-offset-4 hover:underline"
                        >
                          Budget and progress
                        </Link>
                      )}
                    </div>
                    {service.done && !service.completedAt ? (
                      // Finished through a daily task, before there was a board.
                      <Check className="h-5 w-5 text-emerald-700" aria-label="Done" />
                    ) : (
                      <Button
                        type="button"
                        size="sm"
                        variant={service.done ? 'ghost' : 'default'}
                        disabled={change.isPending}
                        onClick={() =>
                          change.mutate(() =>
                            completeService(tenantId, workId, service.id, !service.done),
                          )
                        }
                      >
                        {service.done ? 'Undo' : 'Complete'}
                      </Button>
                    )}
                  </li>
                ))}
              </ol>
            </CardContent>
          </Card>

          {work.costs && work.costs.length > 0 && (
            <Spend
              tenantId={tenantId}
              workId={workId}
              costs={work.costs}
              busy={change.isPending}
              run={change.mutate}
            />
          )}

          <Card>
            <CardHeader>
              <CardTitle className="text-lg">History</CardTitle>
            </CardHeader>
            <CardContent>
              {work.history.length === 0 ? (
                <p className="text-sm text-muted-foreground">Nothing recorded yet.</p>
              ) : (
                <ul className="space-y-2 text-sm">
                  {work.history.map((event, index) => (
                    <li key={index}>
                      {event.text}
                      <span className="block text-xs text-muted-foreground">
                        {when(event.at)}
                        {event.by && ` · ${event.by}`}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </>
      )}
    </div>
  );
}

/** What a sale really cost, where that differs from the plan. Only the owner gets this. */
function Spend({
  tenantId,
  workId,
  costs,
  busy,
  run,
}: {
  tenantId: string;
  workId: string;
  costs: NonNullable<WorkDetail['costs']>;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}) {
  const [values, setValues] = useState<Record<number, string>>(() =>
    Object.fromEntries(
      costs.map((cost) => [cost.line, cost.actual === null ? '' : String(cost.actual)]),
    ),
  );
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Actual spend</CardTitle>
      </CardHeader>
      <CardContent className="flex flex-wrap items-end gap-2">
        {costs.map((cost) => (
          <label key={cost.line} className="block text-xs">
            {cost.name} (planned {formatRupees(cost.planned)})
            <input
              type="number"
              min="0"
              step="0.01"
              value={values[cost.line] ?? ''}
              onChange={(event) => setValues({ ...values, [cost.line]: event.target.value })}
              className={`${INPUT} mt-1 block w-40`}
            />
          </label>
        ))}
        <Button
          type="button"
          size="sm"
          variant="outline"
          disabled={busy}
          onClick={() =>
            run(() =>
              recordSpend(
                tenantId,
                workId,
                Object.fromEntries(
                  Object.entries(values)
                    .filter(([, value]) => value !== '')
                    .map(([line, value]) => [line, Number(value)]),
                ),
              ),
            )
          }
        >
          Save spend
        </Button>
      </CardContent>
    </Card>
  );
}
