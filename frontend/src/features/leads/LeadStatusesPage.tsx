import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  closestCenter,
  DndContext,
  KeyboardSensor,
  PointerSensor,
  useSensor,
  useSensors,
  type DragEndEvent,
} from '@dnd-kit/core';
import {
  arrayMove,
  SortableContext,
  sortableKeyboardCoordinates,
  useSortable,
  verticalListSortingStrategy,
} from '@dnd-kit/sortable';
import { CSS } from '@dnd-kit/utilities';
import { GripVertical } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { TABLE } from '@/components/ui/data-table';
import type { LeadStatus, StatusCategory } from '@/features/leads/lead-api';
import {
  addLeadStatus,
  changeLeadStatus,
  leadStatusesQueryOptions,
  removeLeadStatus,
  reorderLeadStatuses,
} from '@/features/leads/lead-status-api';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 w-full rounded-md border border-input bg-background px-3 text-sm font-normal';

const CATEGORIES: Record<StatusCategory, string> = {
  OPEN: 'Open: still being worked',
  WON: 'Won',
  LOST: 'Lost',
  INVALID: 'Invalid number',
  DO_NOT_CONTACT: 'Do not contact',
};

export function LeadStatusesPage() {
  return (
    <OwnerOnly allow="LEADS_MANAGE">
      {(tenantId, userSub) => (
        <StatusesView key={tenantId} tenantId={tenantId} userSub={userSub} />
      )}
    </OwnerOnly>
  );
}

/** Reads the statuses again. A change stays pending until that is done. */
function useRefreshStatuses(tenantId: string, userSub: string | undefined) {
  const queryClient = useQueryClient();
  const { queryKey } = leadStatusesQueryOptions(userSub, tenantId);
  return () => queryClient.invalidateQueries({ queryKey });
}

function StatusesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const query = useQuery(leadStatusesQueryOptions(userSub, tenantId));
  const refresh = useRefreshStatuses(tenantId, userSub);
  // null: the dialog is closed. 'new': adding. Otherwise the status being renamed.
  const [editing, setEditing] = useState<LeadStatus | 'new' | null>(null);
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: refresh,
  });
  const reorder = useMutation({
    mutationFn: (ids: string[]) => reorderLeadStatuses(tenantId, ids),
    onSettled: refresh,
  });
  const sensors = useSensors(
    useSensor(PointerSensor),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  );

  const loaded = (query.data ?? []).filter((status) => !status.retired);
  // While a new order is being saved, show it rather than the old one.
  const shown = reorder.isPending
    ? reorder.variables.flatMap((id) => loaded.filter((status) => status.id === id))
    : loaded;
  const ids = shown.map((status) => status.id);
  const busy = change.isPending || reorder.isPending;
  const failure = change.error ?? reorder.error ?? query.error;

  function handleDragEnd({ active, over }: DragEndEvent) {
    if (over && active.id !== over.id) {
      reorder.mutate(
        arrayMove(ids, ids.indexOf(String(active.id)), ids.indexOf(String(over.id))),
      );
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Lead statuses</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Name the steps the way you work, and drag them into order. The kind of a status decides
            what happens: open ones need a next call date and stay on daily lists.
          </p>
        </div>
        <Button type="button" size="sm" onClick={() => setEditing('new')}>
          Add status
        </Button>
      </div>
      {Boolean(failure) && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failure, 'Unable to change the statuses.')}
        </p>
      )}
      {!query.data ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading statuses...
          </p>
        )
      ) : (
        <DndContext sensors={sensors} collisionDetection={closestCenter} onDragEnd={handleDragEnd}>
          <div className={TABLE.wrap}>
            <table className={TABLE.table}>
              <thead className={TABLE.head}>
                <tr>
                  <th scope="col" className={TABLE.th}>
                    <span className="sr-only">Order</span>
                  </th>
                  <th scope="col" className={TABLE.th}>
                    Status
                  </th>
                  <th scope="col" className={TABLE.th}>
                    Kind
                  </th>
                  <th scope="col" className={`${TABLE.th} text-center`}>
                    Takes payment
                  </th>
                  <th scope="col" className={TABLE.th}>
                    <span className="sr-only">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                <SortableContext items={ids} strategy={verticalListSortingStrategy}>
                  {shown.map((status) => (
                    <StatusRow
                      key={status.id}
                      tenantId={tenantId}
                      status={status}
                      busy={busy}
                      run={change.mutate}
                      onEdit={() => setEditing(status)}
                    />
                  ))}
                </SortableContext>
              </tbody>
            </table>
          </div>
        </DndContext>
      )}
      {editing && (
        <StatusDialog
          tenantId={tenantId}
          userSub={userSub}
          status={editing === 'new' ? undefined : editing}
          onClose={() => setEditing(null)}
        />
      )}
    </div>
  );
}

function StatusRow({
  tenantId,
  status,
  busy,
  run,
  onEdit,
}: {
  tenantId: string;
  status: LeadStatus;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
  onEdit: () => void;
}) {
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({
    id: status.id,
    disabled: busy,
  });

  function handleDelete() {
    const effect =
      status.builtIn === null
        ? 'Leads already on it keep it.'
        : 'The app uses this status by itself, so it will still appear on leads when that happens.';
    if (window.confirm(`Delete "${status.name}"? ${effect}`)) {
      run(() => removeLeadStatus(tenantId, status.id));
    }
  }

  return (
    <tr
      ref={setNodeRef}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={`${TABLE.row} ${isDragging ? 'relative z-10 bg-secondary shadow-md' : ''}`}
    >
      <td className={`${TABLE.td} w-10`}>
        <button
          type="button"
          aria-label={`Move ${status.name}`}
          className="cursor-grab touch-none rounded p-1 text-muted-foreground active:cursor-grabbing"
          {...attributes}
          {...listeners}
        >
          <GripVertical className="h-4 w-4" aria-hidden="true" />
        </button>
      </td>
      <th scope="row" className={`${TABLE.td} font-medium`}>
        {status.name}
      </th>
      <td className={TABLE.td}>
        <Badge variant="secondary">{CATEGORIES[status.category]}</Badge>
      </td>
      <td className={`${TABLE.td} text-center`}>
        {status.category === 'OPEN' && (
          <input
            type="checkbox"
            aria-label={`${status.name} takes payment`}
            className="h-4 w-4"
            checked={status.takesPayment}
            disabled={busy}
            onChange={(event) =>
              run(() =>
                changeLeadStatus(tenantId, status.id, {
                  name: status.name,
                  takesPayment: event.target.checked,
                }),
              )
            }
          />
        )}
      </td>
      <td className={`${TABLE.td} whitespace-nowrap text-right`}>
        <Button type="button" size="sm" variant="ghost" disabled={busy} onClick={onEdit}>
          Rename
        </Button>
        <Button type="button" size="sm" variant="ghost" disabled={busy} onClick={handleDelete}>
          Delete
        </Button>
      </td>
    </tr>
  );
}

/** Adds a status, or renames one when it is given. */
function StatusDialog({
  tenantId,
  userSub,
  status,
  onClose,
}: {
  tenantId: string;
  userSub: string | undefined;
  status?: LeadStatus;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [name, setName] = useState(status?.name ?? '');
  const [category, setCategory] = useState<StatusCategory>('OPEN');
  const [takesPayment, setTakesPayment] = useState(false);
  const refresh = useRefreshStatuses(tenantId, userSub);
  const save = useMutation({
    mutationFn: () =>
      status
        ? changeLeadStatus(tenantId, status.id, {
            name: name.trim(),
            takesPayment: status.takesPayment,
          })
        : addLeadStatus(tenantId, {
            name: name.trim(),
            category,
            takesPayment: category === 'OPEN' && takesPayment,
          }),
    onSuccess: async () => {
      await refresh();
      onClose();
    },
  });

  // showModal keeps the focus inside and lets Escape close it.
  useEffect(() => {
    dialog.current?.showModal();
  }, []);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (name.trim() && !save.isPending) {
      save.mutate();
    }
  }

  return (
    <dialog
      ref={dialog}
      onClose={onClose}
      aria-labelledby="status-dialog-title"
      className="m-auto w-[calc(100%-2rem)] max-w-md rounded-xl border bg-background p-6 shadow-lg backdrop:bg-black/40"
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <h2 id="status-dialog-title" className="text-lg font-semibold">
          {status ? 'Rename status' : 'Add status'}
        </h2>
        <label className="block space-y-1.5 text-sm font-medium">
          Status name
          <input
            autoFocus
            value={name}
            maxLength={50}
            placeholder="For example, Demo sent"
            onChange={(event) => setName(event.target.value)}
            className={INPUT}
          />
        </label>
        {!status && (
          <>
            <label className="block space-y-1.5 text-sm font-medium">
              Kind
              <select
                value={category}
                onChange={(event) => setCategory(event.target.value as StatusCategory)}
                className={INPUT}
              >
                {(['OPEN', 'WON', 'LOST', 'DO_NOT_CONTACT'] as const).map((option) => (
                  <option key={option} value={option}>
                    {CATEGORIES[option]}
                  </option>
                ))}
              </select>
            </label>
            {category === 'OPEN' && (
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={takesPayment}
                  onChange={(event) => setTakesPayment(event.target.checked)}
                />
                Takes payment
              </label>
            )}
          </>
        )}
        {save.error && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(save.error, 'Unable to save the status.')}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <Button type="button" size="sm" variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" size="sm" disabled={!name.trim() || save.isPending}>
            Save
          </Button>
        </div>
      </form>
    </dialog>
  );
}
