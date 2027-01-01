import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PageHeader } from '@/components/layout/PageHeader';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import {
  deletePrompt,
  KIND_LABELS,
  promptsQueryOptions,
  savePrompt,
  type Prompt,
  type PromptKind,
} from '@/features/ai/ai-api';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';
const EMPTY = { name: '', kind: 'TEXT' as PromptKind, body: '' };

export function PromptsPage() {
  return (
    <OwnerOnly>
      {(tenantId, userSub) => <Prompts key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function Prompts({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const query = useQuery(promptsQueryOptions(userSub, tenantId));
  // 'new' for a prompt not saved yet.
  const [openId, setOpenId] = useState<string | null>(null);
  const opened = query.data?.find((prompt) => prompt.id === openId) ?? null;

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <PageHeader
        title="Prompts"
        subtitle="Your team adds these when generating with AI."
        action={
          <Button type="button" onClick={() => setOpenId('new')}>
            Add prompt
          </Button>
        }
      />
      {query.error != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load the prompts.')}
        </p>
      )}
      {query.data?.length === 0 && (
        <p className="text-sm text-muted-foreground">No prompts yet.</p>
      )}
      <ul className="space-y-3">
        {query.data?.map((prompt) => (
          <li key={prompt.id}>
            <Card>
              <CardContent className="flex items-center justify-between gap-3 pt-6">
                <span className="flex min-w-0 flex-wrap items-center gap-2 font-semibold">
                  {prompt.name}
                  <Badge variant="secondary">{KIND_LABELS[prompt.kind]}</Badge>
                </span>
                <Button type="button" size="sm" onClick={() => setOpenId(prompt.id)}>
                  Open
                </Button>
              </CardContent>
            </Card>
          </li>
        ))}
      </ul>
      {(openId === 'new' || opened) && (
        <PromptDialog
          key={openId}
          tenantId={tenantId}
          userSub={userSub}
          prompt={opened}
          onClose={() => setOpenId(null)}
        />
      )}
    </div>
  );
}

/** Reads a saved prompt until Edit is pressed. A new one starts out editable. */
function PromptDialog({
  tenantId,
  userSub,
  prompt,
  onClose,
}: {
  tenantId: string;
  userSub: string | undefined;
  prompt: Prompt | null;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const dialog = useRef<HTMLDialogElement>(null);
  const [editing, setEditing] = useState(prompt === null);
  const saved = prompt
    ? { name: prompt.name, kind: prompt.kind, body: prompt.body }
    : EMPTY;
  const [form, setForm] = useState(saved);
  const dirty =
    editing && (form.name !== saved.name || form.kind !== saved.kind || form.body !== saved.body);
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: promptsQueryOptions(userSub, tenantId).queryKey }),
  });
  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);

  function close() {
    if (!dirty || window.confirm('Close without saving your changes?')) {
      onClose();
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    change.mutate(() => savePrompt(tenantId, prompt?.id ?? null, form), {
      onSuccess: () => (prompt ? setEditing(false) : onClose()),
    });
  }

  return (
    <dialog
      ref={dialog}
      aria-label={prompt ? prompt.name : 'New prompt'}
      // Escape goes through the same check as the Close button.
      onCancel={(event) => {
        event.preventDefault();
        close();
      }}
      className="m-auto h-[80vh] w-[min(48rem,92vw)] rounded-xl border bg-background p-0 text-foreground shadow-xl backdrop:bg-black/40"
    >
      <form onSubmit={submit} className="flex h-full flex-col gap-3 p-5">
        <div className="grid gap-3 sm:grid-cols-[1fr_12rem]">
          <label className="space-y-1 text-sm font-medium">
            Name
            <input
              required
              maxLength={100}
              readOnly={!editing}
              value={form.name}
              onChange={(event) => setForm({ ...form, name: event.target.value })}
              placeholder="Text generation prompt"
              className={cn(INPUT, !editing && 'bg-muted')}
            />
          </label>
          <label className="space-y-1 text-sm font-medium">
            Step
            <select
              disabled={!editing}
              value={form.kind}
              onChange={(event) => setForm({ ...form, kind: event.target.value as PromptKind })}
              className={cn(INPUT, !editing && 'bg-muted')}
            >
              {Object.entries(KIND_LABELS).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </label>
        </div>
        <label className="flex min-h-0 flex-1 flex-col gap-1 text-sm font-medium">
          Prompt
          <textarea
            required
            maxLength={4000}
            readOnly={!editing}
            value={form.body}
            onChange={(event) => setForm({ ...form, body: event.target.value })}
            className={cn(INPUT, 'flex-1 resize-none font-normal', !editing && 'bg-muted')}
          />
        </label>
        {editing && (
          <p className="text-xs text-muted-foreground">
            {'{business_details}'} and {'{language}'} are filled in from the work.
          </p>
        )}
        {change.error != null && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(change.error, 'Unable to save the prompt.')}
          </p>
        )}
        <div className="flex flex-wrap items-center justify-between gap-2">
          {prompt ? (
            <Button
              type="button"
              variant="outline"
              className="text-destructive"
              disabled={change.isPending}
              onClick={() => {
                if (window.confirm(`Delete "${prompt.name}"?`)) {
                  change.mutate(() => deletePrompt(tenantId, prompt.id), { onSuccess: onClose });
                }
              }}
            >
              Delete
            </Button>
          ) : (
            <span />
          )}
          <span className="flex gap-2">
            <Button type="button" variant="ghost" onClick={close}>
              Close
            </Button>
            {/* Keys keep the click on Edit from also submitting the form. */}
            {editing ? (
              <Button key="save" type="submit" disabled={change.isPending}>
                Save
              </Button>
            ) : (
              <Button key="edit" type="button" onClick={() => setEditing(true)}>
                Edit
              </Button>
            )}
          </span>
        </div>
      </form>
    </dialog>
  );
}
