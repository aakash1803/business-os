import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { aiProgressQueryOptions } from '@/features/ai/ai-api';
import { PageHeader } from '@/components/layout/PageHeader';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { myProfileQueryOptions } from '@/features/profile/profile-query';
import {
  boardQueryOptions,
  workDetailQueryOptions,
  workImageUrl,
  type WorkCard,
} from '@/features/work/board-api';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

export function AiListPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading your work..."
      errorTitle="Unable to load your work"
    >
      {(context, { userSub }) => (
        <List
          key={context.tenantId}
          tenantId={context.tenantId}
          userSub={userSub}
          owner={context.role === 'OWNER'}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

function List({
  tenantId,
  userSub,
  owner,
}: {
  tenantId: string;
  userSub: string | undefined;
  owner: boolean;
}) {
  const board = useQuery(boardQueryOptions(userSub, tenantId));
  const me = useQuery(myProfileQueryOptions(userSub, tenantId));
  const progress = useQuery(aiProgressQueryOptions(userSub, tenantId));
  const failed = board.error ?? me.error ?? progress.error;
  const mine =
    board.data && me.data
      ? board.data.cards.filter(
          (card) =>
            // The owner sees who has what; everyone else sees their own.
            (owner || card.assigneeId === me.data.membershipId) &&
            card.status !== 'DONE' &&
            card.status !== 'CANCELLED',
        )
      : null;

  return (
    <div className="space-y-4">
      <PageHeader title="Generate with AI" subtitle={owner ? 'All open work and who has it.' : 'The work assigned to you.'} />
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to load your work.')}
        </p>
      )}
      {mine === null ? (
        failed == null && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading...
          </p>
        )
      ) : mine.length === 0 ? (
        <p className="text-sm text-muted-foreground">{owner ? 'There is no open work.' : 'No work is assigned to you.'}</p>
      ) : (
        mine.map((card) => (
          <Row
            key={card.id}
            tenantId={tenantId}
            userSub={userSub}
            card={card}
            showAssignee={owner}
            progress={progress.data?.find((each) => each.workId === card.id)}
          />
        ))
      )}
    </div>
  );
}

function Row({
  tenantId,
  userSub,
  card,
  showAssignee,
  progress,
}: {
  tenantId: string;
  userSub: string | undefined;
  card: WorkCard;
  showAssignee: boolean;
  /** Missing until something has been sent to a model for this work. */
  progress: { approvedStepIds: string[] } | undefined;
}) {
  const query = useQuery(workDetailQueryOptions(userSub, tenantId, card.id));
  const [more, setMore] = useState(false);
  const work = query.data;
  const details = work?.businessDetails ?? '';
  // In the order they are made: text, then image, then video.
  const steps = ['TEXT', 'IMAGE', 'VIDEO'].flatMap(
    (type) => work?.services.filter((service) => service.type === type) ?? [],
  );
  const usesAi = steps.length > 0;
  const completed = (step: { id: string; done: boolean }) =>
    step.done || Boolean(progress?.approvedStepIds.includes(step.id));

  return (
    <Card>
      <CardContent className="flex flex-wrap items-start gap-4 pt-6">
        <div className="min-w-0 flex-1 space-y-2">
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="font-semibold">{card.title}</h2>
            {showAssignee && (
              <span className="flex items-center gap-1.5 text-sm">
                {card.assignee && 'Assigned to'}
                <span className="rounded-md border border-black bg-yellow-300 px-2 py-0.5 font-semibold text-black">
                  {card.assignee ?? 'Unassigned'}
                </span>
              </span>
            )}
            {usesAi && (
              <ol aria-label="Progress" className="flex items-center">
                {steps.map((step, index) => (
                  <li key={step.id} className="flex items-center">
                    {index > 0 && <span className="h-0.5 w-5 bg-border" />}
                    <span
                      title={`${step.title}: ${completed(step) ? 'completed' : 'not completed'}`}
                      aria-label={`${step.title}: ${completed(step) ? 'completed' : 'not completed'}`}
                      className={cn(
                        'flex h-7 w-7 items-center justify-center rounded-full border text-xs font-semibold',
                        completed(step)
                          ? 'border-emerald-600 bg-emerald-600 text-white'
                          : 'bg-background text-muted-foreground',
                      )}
                    >
                      {index + 1}
                    </span>
                  </li>
                ))}
              </ol>
            )}
          </div>
          <p className="text-sm text-muted-foreground">{card.phone}</p>
          {query.isError && (
            <p role="alert" className="text-sm text-destructive">
              Unable to load the details.
            </p>
          )}
          {details && (
            <p className={cn('whitespace-pre-wrap text-sm', !more && 'line-clamp-3')}>{details}</p>
          )}
          {details.length > 200 && (
            <button type="button" className="text-sm text-primary" onClick={() => setMore(!more)}>
              {more ? 'Show less' : 'Show more'}
            </button>
          )}
          {work && work.images.length > 0 && (
            <ul className="flex flex-wrap gap-2">
              {work.images.map((name, index) => (
                <li key={name}>
                  <img
                    src={workImageUrl(tenantId, card.id, name)}
                    alt={`Client image ${index + 1}`}
                    className="h-20 w-20 rounded-lg border object-cover"
                  />
                </li>
              ))}
            </ul>
          )}
          {work && !usesAi && (
            <p className="text-sm text-muted-foreground">Nothing here is made with AI.</p>
          )}
        </div>
        {usesAi && (
          <Link to={`/workspaces/${tenantId}/ai/${card.id}`} className={buttonVariants()}>
            {progress ? 'Continue' : 'Proceed'}
          </Link>
        )}
      </CardContent>
    </Card>
  );
}
