import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { TABLE } from '@/components/ui/data-table';
import { SortableList, SortableRow } from '@/components/ui/sortable';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import {
  deleteTemplate,
  reorderTemplates,
  saveTemplate,
  templatesQueryOptions,
  type Behaviour,
  type FieldKind,
  type TaskAction,
  type TaskField,
  type TaskTemplate,
  type WorkKind,
} from '@/features/tasks/task-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';
const KINDS: Record<WorkKind, string> = { GENERAL: 'General', LEAD_CALLING: 'Lead calling' };

export function TaskTypesPage() {
  return (
    <OwnerOnly allow="TASKS_ASSIGN">
      {(tenantId, userSub) => <TypesView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function TypesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const options = templatesQueryOptions(userSub, tenantId);
  const query = useQuery(options);
  // null: the dialog is closed. 'new': adding. Otherwise the type being edited.
  const [editing, setEditing] = useState<TaskTemplate | 'new' | null>(null);
  const refresh = () => queryClient.invalidateQueries({ queryKey: options.queryKey });
  const remove = useMutation({
    mutationFn: (id: string) => deleteTemplate(tenantId, id),
    onSettled: refresh,
  });
  const reorder = useMutation({
    mutationFn: (ids: string[]) => reorderTemplates(tenantId, ids),
    onSettled: refresh,
  });

  const loaded = query.data ?? [];
  // While a new order is being saved, show it rather than the old one.
  const shown = reorder.isPending
    ? reorder.variables.flatMap((id) => loaded.filter((template) => template.id === id))
    : loaded;
  const busy = remove.isPending || reorder.isPending;
  const failed = remove.error ?? reorder.error ?? query.error;

  function handleDelete(template: TaskTemplate) {
    if (window.confirm(`Delete "${template.title}"? Tasks already given stay as they are.`)) {
      remove.mutate(template.id);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Task types</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Add the work you give out often, and drag it into order. One-off tasks need no type.
          </p>
        </div>
        <Button type="button" size="sm" onClick={() => setEditing('new')}>
          Add task type
        </Button>
      </div>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to change the task types.')}
        </p>
      )}
      {!query.data ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading task types...
          </p>
        )
      ) : shown.length === 0 ? (
        <p className="text-sm text-muted-foreground">No task types yet. Add the first one.</p>
      ) : (
        <SortableList ids={shown.map((template) => template.id)} onReorder={reorder.mutate}>
          <div className={TABLE.wrap}>
            <table className={TABLE.table}>
              <thead className={TABLE.head}>
                <tr>
                  <th scope="col" className={TABLE.th}>
                    <span className="sr-only">Order</span>
                  </th>
                  <th scope="col" className={TABLE.th}>
                    Task type
                  </th>
                  <th scope="col" className={TABLE.th}>
                    Kind
                  </th>
                  <th scope="col" className={`${TABLE.th} text-center`}>
                    Fields
                  </th>
                  <th scope="col" className={`${TABLE.th} text-center`}>
                    Actions
                  </th>
                  <th scope="col" className={`${TABLE.th} text-right`}>
                    Incentive
                  </th>
                  <th scope="col" className={TABLE.th}>
                    <span className="sr-only">Edit or delete</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {shown.map((template) => (
                  <SortableRow
                    key={template.id}
                    id={template.id}
                    name={template.title}
                    disabled={busy}
                  >
                    <th scope="row" className={`${TABLE.td} font-medium`}>
                      {template.title}
                    </th>
                    <td className={TABLE.td}>
                      <Badge variant="secondary">{KINDS[template.kind]}</Badge>
                    </td>
                    <td className={`${TABLE.td} text-center`}>{template.fields.length}</td>
                    <td className={`${TABLE.td} text-center`}>{template.actions.length}</td>
                    <td className={`${TABLE.td} text-right`}>
                      {template.incentive != null ? `₹${template.incentive}` : '—'}
                    </td>
                    <td className={`${TABLE.td} whitespace-nowrap text-right`}>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        disabled={busy}
                        onClick={() => setEditing(template)}
                      >
                        Edit
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="ghost"
                        disabled={busy}
                        onClick={() => handleDelete(template)}
                      >
                        Delete
                      </Button>
                    </td>
                  </SortableRow>
                ))}
              </tbody>
            </table>
          </div>
        </SortableList>
      )}
      {editing && (
        <TypeDialog
          tenantId={tenantId}
          template={editing === 'new' ? null : editing}
          onSaved={async () => {
            await refresh();
            setEditing(null);
          }}
          onClose={() => setEditing(null)}
        />
      )}
    </div>
  );
}

/** Adds a task type, or edits one when it is given. */
function TypeDialog({
  tenantId,
  template,
  onSaved,
  onClose,
}: {
  tenantId: string;
  template: TaskTemplate | null;
  onSaved: () => unknown;
  onClose: () => void;
}) {
  const [title, setTitle] = useState(template?.title ?? '');
  const [kind, setKind] = useState<WorkKind>(template?.kind ?? 'GENERAL');
  const [fields, setFields] = useState<TaskField[]>(template?.fields ?? []);
  const [actions, setActions] = useState<TaskAction[]>(template?.actions ?? []);
  const [incentive, setIncentive] = useState(String(template?.incentive ?? ''));
  const save = useMutation({
    mutationFn: () =>
      saveTemplate(
        tenantId,
        {
          title: title.trim(),
          kind,
          fields,
          actions,
          incentive: kind === 'GENERAL' && incentive ? Number(incentive) : null,
        },
        template?.id,
      ),
    onSuccess: onSaved,
  });
  const dialog = useRef<HTMLDialogElement>(null);
  // showModal keeps the focus inside and lets Escape close it.
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  const ready =
    title.trim() !== '' &&
    fields.every((field) => field.label.trim()) &&
    actions.every((action) => action.name.trim());

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !save.isPending) {
      save.mutate();
    }
  }

  const changeField = (index: number, change: Partial<TaskField>) =>
    setFields(fields.map((field, at) => (at === index ? { ...field, ...change } : field)));
  const changeAction = (index: number, change: Partial<TaskAction>) =>
    setActions(actions.map((action, at) => (at === index ? { ...action, ...change } : action)));

  return (
    <dialog
      ref={dialog}
      onClose={onClose}
      aria-labelledby="type-dialog-title"
      className="m-auto max-h-[90vh] w-[calc(100%-2rem)] max-w-xl overflow-y-auto rounded-xl border bg-background p-6 shadow-lg backdrop:bg-black/40"
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <h2 id="type-dialog-title" className="text-lg font-semibold">
          {template ? 'Edit task type' : 'Add task type'}
        </h2>
        <div className="flex flex-wrap gap-2">
          <input
            aria-label="Title of the task type"
            placeholder="For example, Cold calling"
            maxLength={100}
            value={title}
            onChange={(event) => setTitle(event.target.value)}
            className={`${INPUT} min-w-0 flex-1`}
          />
          <select
            aria-label="Kind of work"
            value={kind}
            disabled={template !== null}
            onChange={(event) => setKind(event.target.value as WorkKind)}
            className={INPUT}
          >
            <option value="GENERAL">{KINDS.GENERAL}</option>
            <option value="LEAD_CALLING">{KINDS.LEAD_CALLING}</option>
          </select>
        </div>
        {kind === 'GENERAL' && (
          <label className="flex flex-wrap items-center gap-2 text-sm font-medium">
            Incentive per task, ₹ (optional)
            <input
              type="number"
              min="1"
              step="0.01"
              value={incentive}
              onChange={(event) => setIncentive(event.target.value)}
              className={`${INPUT} w-32`}
            />
          </label>
        )}
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Details you fill in when assigning</legend>
          {fields.map((field, index) => (
            <div key={index} className="flex flex-wrap items-center gap-2">
              <input
                aria-label="Name of the field"
                maxLength={100}
                value={field.label}
                onChange={(event) => changeField(index, { label: event.target.value })}
                className={INPUT}
              />
              <select
                aria-label="Type of the field"
                value={field.kind}
                onChange={(event) =>
                  changeField(index, { kind: event.target.value as FieldKind })
                }
                className={INPUT}
              >
                <option value="TEXT">Text</option>
                <option value="NUMBER">Number</option>
                <option value="DATE">Date</option>
                <option value="LINK">Link</option>
              </select>
              <label className="flex items-center gap-1.5 text-xs">
                <input
                  type="checkbox"
                  checked={field.required}
                  onChange={(event) => changeField(index, { required: event.target.checked })}
                />
                Required
              </label>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                onClick={() => setFields(fields.filter((_, at) => at !== index))}
              >
                Remove
              </Button>
            </div>
          ))}
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={fields.length >= 10}
            onClick={() => setFields([...fields, { label: '', kind: 'TEXT', required: false }])}
          >
            Add field
          </Button>
        </fieldset>
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Actions the employee can take</legend>
          {actions.map((action, index) => (
            <div key={index} className="flex flex-wrap items-center gap-2">
              <input
                aria-label="Name of the action"
                maxLength={100}
                value={action.name}
                onChange={(event) => changeAction(index, { name: event.target.value })}
                className={INPUT}
              />
              <select
                aria-label="What the action does"
                value={action.behaviour}
                onChange={(event) =>
                  changeAction(index, { behaviour: event.target.value as Behaviour })
                }
                className={INPUT}
              >
                <option value="LOG">Only record it</option>
                <option value="SEND_PLAN">Send plan on WhatsApp</option>
                <option value="TAKE_PAYMENT">Take payment</option>
              </select>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                onClick={() => setActions(actions.filter((_, at) => at !== index))}
              >
                Remove
              </Button>
            </div>
          ))}
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={actions.length >= 10}
            onClick={() => setActions([...actions, { name: '', behaviour: 'LOG' }])}
          >
            Add action
          </Button>
        </fieldset>
        {save.isError && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(save.error, 'Unable to save this task type.')}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <Button type="button" size="sm" variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" size="sm" disabled={!ready || save.isPending}>
            Save
          </Button>
        </div>
      </form>
    </dialog>
  );
}
