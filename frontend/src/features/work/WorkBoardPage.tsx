import { useState, type ReactNode } from 'react';
import {
  DndContext,
  PointerSensor,
  TouchSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
} from '@dnd-kit/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { Button } from '@/components/ui/button';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { myProfileQueryOptions } from '@/features/profile/profile-query';
import {
  boardKeys,
  boardQueryOptions,
  moveWork,
  STATUS_LABELS,
  WORK_STATUSES,
  type Board,
  type WorkCard,
  type WorkStatus,
} from '@/features/work/board-api';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

// Letting go of a dragged card also clicks it, which would follow the link and open the card.
const stopClick = (event: Event) => event.preventDefault();
const ignoreDropClick = () => window.addEventListener('click', stopClick, true);
// The click arrives just after the drop, so wait for it before listening stops.
const allowClicksAgain = () => {
  setTimeout(() => window.removeEventListener('click', stopClick, true), 0);
};

export function WorkBoardPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading work..."
      errorTitle="Unable to load the work"
    >
      {(context, { userSub }) => (
        <BoardView key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
      )}
    </TenantWorkspaceBoundary>
  );
}

function BoardView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const options = boardQueryOptions(userSub, tenantId);
  const query = useQuery(options);
  const [cancelled, setCancelled] = useState(false);
  const me = useQuery(myProfileQueryOptions(userSub, tenantId)).data;
  // Null until someone is picked, so that the board opens on your own work.
  const [picked, setPicked] = useState<string | null>(null);
  const person = picked ?? me?.membershipId ?? '';
  const move = useMutation({
    mutationFn: ({ id, status }: { id: string; status: WorkStatus }) =>
      moveWork(tenantId, id, status),
    // The card stays where it was dropped while it is being saved.
    onMutate: async ({ id, status }) => {
      await queryClient.cancelQueries({ queryKey: options.queryKey });
      queryClient.setQueryData<Board>(options.queryKey, (board) =>
        board
          ? {
              ...board,
              cards: board.cards.map((card) => (card.id === id ? { ...card, status } : card)),
            }
          : board,
      );
    },
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: boardKeys.all(userSub, tenantId) }),
  });
  // A short drag or a held finger moves a card; a tap opens it.
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 8 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 250, tolerance: 8 } }),
  );
  const failed = move.error ?? query.error;
  const cards = (query.data?.cards ?? []).filter(
    (card) => !person || (card.assigneeId ?? 'none') === person,
  );
  const columns = WORK_STATUSES.filter((status) => status !== 'CANCELLED' || cancelled);

  function handleDragEnd({ active, over }: DragEndEvent) {
    allowClicksAgain();
    const card = cards.find((each) => each.id === active.id);
    const status = over?.id as WorkStatus | undefined;
    if (card && status && status !== card.status) {
      move.mutate({ id: card.id, status });
    }
  }

  return (
    <div className="space-y-4">
      <PageHeader title="Work board" subtitle="Drag a card to move it. Open it to see the details." />
      <div className="flex flex-wrap items-center gap-2">
        <select
          aria-label="Show work of"
          value={person}
          onChange={(event) => setPicked(event.target.value)}
          className="h-9 rounded-md border border-input bg-background px-3 text-sm"
        >
          <option value="">Everyone</option>
          <option value="none">Unassigned</option>
          {query.data?.people.map((each) => (
            <option key={each.membershipId} value={each.membershipId}>
              {each.name}
            </option>
          ))}
        </select>
        <Button type="button" size="sm" variant="outline" onClick={() => setCancelled(!cancelled)}>
          {cancelled ? 'Hide cancelled' : 'Show cancelled'}
        </Button>
      </div>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to move this work.')}
        </p>
      )}
      {!query.data ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading work...
          </p>
        )
      ) : (
        <DndContext
          sensors={sensors}
          onDragStart={ignoreDropClick}
          onDragEnd={handleDragEnd}
          onDragCancel={allowClicksAgain}
        >
          <div className="flex gap-3 overflow-x-auto pb-3">
            {columns.map((status) => {
              const inColumn = cards.filter((card) => card.status === status);
              return (
                <Column key={status} status={status} count={inColumn.length}>
                  {inColumn.map((card) => (
                    <Card key={card.id} tenantId={tenantId} card={card} />
                  ))}
                </Column>
              );
            })}
          </div>
        </DndContext>
      )}
    </div>
  );
}

function Column({
  status,
  count,
  children,
}: {
  status: WorkStatus;
  count: number;
  children: ReactNode;
}) {
  const { setNodeRef, isOver } = useDroppable({ id: status });
  return (
    <section
      ref={setNodeRef}
      aria-label={STATUS_LABELS[status]}
      className={cn(
        'min-h-64 w-64 shrink-0 space-y-2 rounded-xl bg-slate-100 p-3 xl:min-w-0 xl:flex-1',
        isOver && 'ring-2 ring-primary',
      )}
    >
      <h2 className="flex justify-between text-sm font-semibold text-slate-700">
        {STATUS_LABELS[status]}
        <span className="font-normal text-muted-foreground">{count}</span>
      </h2>
      {children}
    </section>
  );
}

function Card({ tenantId, card }: { tenantId: string; card: WorkCard }) {
  const { setNodeRef, attributes, listeners, transform, isDragging } = useDraggable({
    id: card.id,
  });
  return (
    <Link
      ref={setNodeRef}
      to={`/workspaces/${tenantId}/work/${card.id}`}
      {...attributes}
      {...listeners}
      // The browser's own link dragging would get in the way.
      draggable={false}
      style={transform ? { transform: `translate(${transform.x}px, ${transform.y}px)` } : undefined}
      className={cn(
        'block touch-manipulation space-y-2 rounded-lg border bg-background p-3 text-sm shadow-sm hover:shadow-md',
        isDragging && 'relative z-10 shadow-lg',
      )}
    >
      <span className="block font-semibold">{card.title}</span>
      <span className="block text-xs text-muted-foreground">
        {card.client === card.phone ? card.phone : `${card.client} · ${card.phone}`}
      </span>
      <span className="flex items-center justify-between gap-2 text-xs">
        <span className={cn(!card.assignee && 'italic text-muted-foreground')}>
          {card.assignee ?? 'Unassigned'}
        </span>
        <span className="tabular-nums text-muted-foreground">
          {card.done}/{card.total} done
        </span>
      </span>
      {!card.paid && (
        <span className="inline-block rounded bg-yellow-300 px-2 py-0.5 text-xs font-semibold text-yellow-950">
          Not paid
        </span>
      )}
    </Link>
  );
}
