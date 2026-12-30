import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import {
  deleteTemplate,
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
  const [editing, setEditing] = useState<TaskTemplate | null>(null);
  // A new key after saving empties the form.
  const [saved, setSaved] = useState(0);
  const refresh = () => queryClient.invalidateQueries({ queryKey: options.queryKey });
  const remove = useMutation({
    mutationFn: (id: string) => deleteTemplate(tenantId, id),
    onSettled: refresh,
  });
  const failed = remove.error ?? query.error;

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <h1 className="text-2xl font-bold tracking-tight text-slate-900">Task types</h1>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to load the task types.')}
        </p>
      )}
      {query.data?.length === 0 && (
        <p className="text-sm text-muted-foreground">
          Add the work you give out often. One-off tasks need no type.
        </p>
      )}
      <ul className="space-y-2">
        {query.data?.map((template) => (
          <li
            key={template.id}
            className="flex flex-wrap items-center justify-between gap-2 rounded-lg border px-4 py-3"
          >
            <span className="text-sm">
              <span className="font-semibold">{template.title}</span>
              <span className="text-muted-foreground">
                {' '}
                · {KINDS[template.kind]} · {template.fields.length} fields ·{' '}
                {template.actions.length} actions
              </span>
            </span>
            <span className="flex gap-2">
              <Button type="button" size="sm" variant="outline" onClick={() => setEditing(template)}>
                Edit
              </Button>
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={remove.isPending}
                onClick={() => {
                  if (
                    window.confirm(`Delete "${template.title}"? Tasks already given stay as they are.`)
                  ) {
                    remove.mutate(template.id);
                    setEditing(null);
                  }
                }}
              >
                Delete
              </Button>
            </span>
          </li>
        ))}
      </ul>
      <TypeForm
        key={editing?.id ?? `new-${saved}`}
        tenantId={tenantId}
        template={editing}
        onSaved={() => {
          setEditing(null);
          setSaved((count) => count + 1);
          return refresh();
        }}
        onCancel={() => setEditing(null)}
      />
    </div>
  );
}

function TypeForm({
  tenantId,
  template,
  onSaved,
  onCancel,
}: {
  tenantId: string;
  template: TaskTemplate | null;
  onSaved: () => unknown;
  onCancel: () => void;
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
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">{template ? 'Edit task type' : 'Add a task type'}</CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={handleSubmit} className="space-y-4">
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
          <div className="flex gap-2">
            <Button type="submit" disabled={!ready || save.isPending}>
              Save
            </Button>
            {template && (
              <Button type="button" variant="outline" onClick={onCancel}>
                Cancel
              </Button>
            )}
          </div>
        </form>
      </CardContent>
    </Card>
  );
}
