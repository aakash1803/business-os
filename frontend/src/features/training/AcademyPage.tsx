import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowDown, ArrowUp } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { ProgressBar } from '@/features/leads/ProgressBar';
import {
  trainingItemsQueryOptions,
  trainingKeys,
  trainingProgressQueryOptions,
} from '@/features/training/training-query';
import { getErrorMessage } from '@/lib/errors';
import {
  addTrainingItem,
  changeTrainingItem,
  deleteTrainingItem,
  moveTrainingItem,
  trainingFileUrl,
} from '@/services/training-service';
import type { RoleTraining, TrainingItem } from '@/types/training';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

export function AcademyPage() {
  return (
    <OwnerOnly allow="TRAINING_MANAGE">
      {(tenantId, userSub) => <AcademyView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function AcademyView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const items = useQuery(trainingItemsQueryOptions(userSub, tenantId));
  const team = useQuery(trainingProgressQueryOptions(userSub, tenantId));

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Academy</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Employees go through each role's items in order. Lead work stays closed until every
          required item is done, including required items you add later.
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-lg">Team progress</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          {team.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(team.error, 'Unable to load progress.')}
            </p>
          ) : team.data?.length === 0 ? (
            <p className="text-sm text-muted-foreground">No employees yet.</p>
          ) : (
            team.data?.map((person) => (
              <details key={person.membershipId} className="space-y-2">
                <summary className="cursor-pointer text-sm">
                  <span className="font-semibold">{person.name}</span>
                  <span className="text-muted-foreground">
                    {' '}
                    · {person.training.done} of {person.training.total} done
                    {person.training.requiredLeft > 0 &&
                      `, ${person.training.requiredLeft} required left`}
                  </span>
                </summary>
                <ProgressBar
                  done={person.training.done}
                  total={person.training.total}
                  label={`Training done by ${person.name}`}
                />
                <ul className="space-y-0.5 pl-4 text-sm text-muted-foreground">
                  {person.training.steps.map((step) => (
                    <li key={step.itemId}>
                      {step.completedAt ? '✓' : '○'} {step.title}
                    </li>
                  ))}
                </ul>
              </details>
            ))
          )}
        </CardContent>
      </Card>

      {items.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(items.error, 'Unable to load training items.')}
        </p>
      ) : items.data?.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          Create a role first; training is set for each role.
        </p>
      ) : (
        items.data?.map((role) => (
          <RoleCard key={role.roleId} tenantId={tenantId} userSub={userSub} role={role} />
        ))
      )}
    </div>
  );
}

function RoleCard({
  tenantId,
  userSub,
  role,
}: {
  tenantId: string;
  userSub: string | undefined;
  role: RoleTraining;
}) {
  const queryClient = useQueryClient();
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: trainingKeys.all(userSub, tenantId) });
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: refresh,
  });

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">{role.roleName}</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {change.isError && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(change.error, 'Unable to change the training.')}
          </p>
        )}
        {role.items.length === 0 ? (
          <p className="text-sm text-muted-foreground">No training yet.</p>
        ) : (
          <ol className="divide-y rounded-lg border">
            {role.items.map((item, index) => (
              <ItemRow
                key={item.itemId}
                tenantId={tenantId}
                item={item}
                first={index === 0}
                last={index === role.items.length - 1}
                busy={change.isPending}
                run={change.mutate}
              />
            ))}
          </ol>
        )}
        {/* A new key after each addition empties the form. */}
        <AddItem
          key={role.items.length}
          tenantId={tenantId}
          roleId={role.roleId}
          onAdded={refresh}
        />
      </CardContent>
    </Card>
  );
}

function ItemRow({
  tenantId,
  item,
  first,
  last,
  busy,
  run,
}: {
  tenantId: string;
  item: TrainingItem;
  first: boolean;
  last: boolean;
  busy: boolean;
  run: (action: () => Promise<void>) => void;
}) {
  return (
    <li className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
      <a
        href={item.url ?? trainingFileUrl(tenantId, item.itemId)}
        target="_blank"
        rel="noreferrer"
        className="text-sm font-medium text-primary underline-offset-4 hover:underline"
      >
        {item.title}
      </a>
      <div className="flex items-center gap-2">
        <label className="flex items-center gap-1.5 text-xs">
          <input
            type="checkbox"
            checked={item.required}
            disabled={busy}
            onChange={(event) =>
              run(() =>
                changeTrainingItem(tenantId, item.itemId, {
                  title: item.title,
                  required: event.target.checked,
                }),
              )
            }
          />
          Required
        </label>
        <Button
          type="button"
          size="icon"
          variant="ghost"
          aria-label={`Move ${item.title} up`}
          disabled={first || busy}
          onClick={() => run(() => moveTrainingItem(tenantId, item.itemId, true))}
        >
          <ArrowUp className="h-4 w-4" aria-hidden="true" />
        </Button>
        <Button
          type="button"
          size="icon"
          variant="ghost"
          aria-label={`Move ${item.title} down`}
          disabled={last || busy}
          onClick={() => run(() => moveTrainingItem(tenantId, item.itemId, false))}
        >
          <ArrowDown className="h-4 w-4" aria-hidden="true" />
        </Button>
        <Button
          type="button"
          size="sm"
          variant="outline"
          disabled={busy}
          onClick={() => {
            if (window.confirm(`Delete "${item.title}"? Progress on it is removed too.`)) {
              run(() => deleteTrainingItem(tenantId, item.itemId));
            }
          }}
        >
          Delete
        </Button>
      </div>
    </li>
  );
}

function AddItem({
  tenantId,
  roleId,
  onAdded,
}: {
  tenantId: string;
  roleId: string;
  onAdded: () => unknown;
}) {
  const [title, setTitle] = useState('');
  const [url, setUrl] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [required, setRequired] = useState(false);
  const add = useMutation({
    mutationFn: () =>
      addTrainingItem(tenantId, {
        roleId,
        title: title.trim(),
        required,
        ...(file ? { file } : { url: url.trim() }),
      }),
    onSuccess: onAdded,
  });
  const ready = title.trim() !== '' && (file !== null) !== (url.trim() !== '');

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !add.isPending) {
      add.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-2">
      <div className="grid gap-2 sm:grid-cols-2">
        <input
          aria-label="Title of the new item"
          placeholder="Title"
          maxLength={200}
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          className={INPUT}
        />
        <input
          type="url"
          aria-label="Link of the new item"
          placeholder="YouTube, Drive or web link"
          maxLength={2000}
          value={url}
          onChange={(event) => setUrl(event.target.value)}
          className={INPUT}
        />
      </div>
      <label className="block text-xs text-muted-foreground">
        Or a document (PDF, JPG or PNG, up to 5 MB) instead of a link
        <input
          type="file"
          accept="application/pdf,image/jpeg,image/png"
          onChange={(event) => setFile(event.target.files?.[0] ?? null)}
          className="mt-1 block text-sm"
        />
      </label>
      <label className="flex items-center gap-1.5 text-sm">
        <input
          type="checkbox"
          checked={required}
          onChange={(event) => setRequired(event.target.checked)}
        />
        Required before work
      </label>
      {add.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(add.error, 'Unable to add the item.')}
        </p>
      )}
      <Button type="submit" size="sm" disabled={!ready || add.isPending}>
        {add.isPending ? 'Adding...' : 'Add item'}
      </Button>
    </form>
  );
}
