import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Check } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import {
  aiHistoryQueryOptions,
  aiKeys,
  aiSessionsQueryOptions,
  approveMessage,
  promptsQueryOptions,
  saveExchange,
  type Prompt,
  type SavedMessage,
  type StepKind,
} from '@/features/ai/ai-api';
import {
  helperStatusQueryOptions,
  savePairingKey,
  type HelperStatus,
} from '@/features/ai/helper-client';
import { composePrompt, readImages, transcript } from '@/features/ai/prompt';
import { PROVIDERS, type ProviderId } from '@/features/ai/providers';
import { generate, resume, stopRun, useRunState } from '@/features/ai/runs';
import {
  approvedMessage,
  EMPTY_DRAFT,
  providerOf,
  sampleReply,
  type Draft,
} from '@/features/ai/step-state';
import { StepChat, type Imports } from '@/features/ai/StepChat';
import { Button } from '@/components/ui/button';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { workDetailQueryOptions, workImageUrl, type WorkDetail } from '@/features/work/board-api';
import { fillPrompt } from '@/features/work/work-api';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

const ORDER: StepKind[] = ['TEXT', 'IMAGE', 'VIDEO'];
const TITLES: Record<StepKind, string> = {
  TEXT: 'Generate text',
  IMAGE: 'Generate image',
  VIDEO: 'Generate video',
};

interface Step {
  id: string;
  kind: StepKind;
  title: string;
}

// Unsent text stays while the app is open, so that moving to another screen does not lose it.
const drafts = new Map<string, Draft>();

export function AiWorkPage() {
  const { tenantId, workId = '' } = useParams<{ tenantId: string; workId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading work..."
      errorTitle="Unable to load this work"
    >
      {(context, { userSub }) => (
        <Work key={workId} tenantId={context.tenantId} workId={workId} userSub={userSub} />
      )}
    </TenantWorkspaceBoundary>
  );
}

function Work({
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
  const prompts = useQuery(promptsQueryOptions(userSub, tenantId));
  const history = useQuery(aiHistoryQueryOptions(userSub, tenantId, workId));
  const draftKey = (stepId: string) => `${userSub}:${workId}:${stepId}`;
  const [, redraw] = useState(0);
  const [active, setActive] = useState<string | null>(null);
  const draftOf = (stepId: string) => drafts.get(draftKey(stepId)) ?? EMPTY_DRAFT;
  const setDraft = (stepId: string, draft: Draft) => {
    drafts.set(draftKey(stepId), draft);
    redraw((count) => count + 1);
  };
  const helper = useQuery(helperStatusQueryOptions);
  const refresh = () => queryClient.invalidateQueries({ queryKey: aiKeys.all(userSub, tenantId) });
  // Saving carries on even if the page is left while it happens.
  const change = useMutation({
    mutationFn: async ({ action }: { stepId: string; action: () => Promise<void> }) => {
      await action();
      await queryClient.invalidateQueries({ queryKey: aiKeys.all(userSub, tenantId) });
    },
  });

  const work = query.data;
  const failed = change.error ?? query.error ?? history.error ?? prompts.error;
  const steps: Step[] = ORDER.flatMap((kind) =>
    (work?.services ?? [])
      .filter((service) => service.type === kind)
      .map((service) => ({ id: service.id, kind, title: service.title })),
  );
  const savedOf = (stepId: string) =>
    (history.data ?? []).filter((message) => message.stepId === stepId);
  // Opens where the work was left: the first step with nothing approved.
  const open =
    active ?? (steps.find((step) => !approvedMessage(savedOf(step.id))) ?? steps[0])?.id;

  const target = (stepId: string) => ({
    key: draftKey(stepId),
    tenantId,
    workId,
    stepId,
    onSaved: refresh,
  });

  function send(step: Step) {
    const draft = draftOf(step.id);
    const saved = savedOf(step.id);
    const provider = providerOf(step.kind, draft, saved);
    const text = draft.text.trim();

    // Images and videos are still placeholders.
    if (step.kind !== 'TEXT') {
      const attempt = saved.filter((message) => message.role === 'REPLY').length + 1;
      change.mutate({
        stepId: step.id,
        action: async () => {
          await saveExchange(tenantId, workId, {
            stepId: step.id,
            provider,
            text,
            blocks: draft.blocks,
            reply: sampleReply(step.kind, attempt),
          });
          drafts.delete(draftKey(step.id));
        },
      });
      return;
    }

    void generate(
      target(step.id),
      async () => {
        // Read now, not from the screen: someone else may have worked on this since it opened.
        const [sessions, everything] = await Promise.all([
          queryClient.fetchQuery({
            ...aiSessionsQueryOptions(userSub, tenantId, workId),
            staleTime: 0,
          }),
          queryClient.fetchQuery({
            ...aiHistoryQueryOptions(userSub, tenantId, workId),
            staleTime: 0,
          }),
        ]);
        return {
          provider,
          sessionKey: workId,
          sessionId: sessions.find((each) => each.provider === provider)?.sessionId ?? null,
          prompt: composePrompt(text, draft.blocks),
          // Images and videos are samples, so only the text conversation is worth sending.
          history: transcript(
            everything,
            steps.filter((each) => each.kind === 'TEXT'),
          ),
          images: await readImages(draft.blocks),
        };
      },
      { text, blocks: draft.blocks },
    ).then(
      // Only once it is saved, so that a failure leaves everything typed.
      () => {
        drafts.delete(draftKey(step.id));
        redraw((count) => count + 1);
      },
      () => {},
    );
  }

  return (
    <div className="mx-auto max-w-4xl space-y-4">
      <Link
        to={`/workspaces/${tenantId}/ai`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to Generate with AI
      </Link>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to load this work.')}
        </p>
      )}
      {!work || !history.data ? (
        !query.isError &&
        !history.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading...
          </p>
        )
      ) : (
        <>
          <div>
            <h1 className="text-2xl font-bold tracking-tight">{work.card.title}</h1>
            <p className="text-sm text-muted-foreground">
              {work.card.phone}
            </p>
          </div>
          {steps.some((step) => step.kind === 'TEXT') && (
            <HelperNotice status={helper.data} onRetry={() => void helper.refetch()} />
          )}
          {steps.length === 0 && (
            <p className="text-sm text-muted-foreground">Nothing in this work is made with AI.</p>
          )}
          <ol>
            {steps.map((step, index) => {
              const done = approvedMessage(savedOf(step.id)) !== undefined;
              const next = steps[index + 1];
              return (
                <li key={step.id} className="relative pb-6 pl-11 last:pb-0">
                  {next && <span className="absolute bottom-0 left-4 top-8 w-px bg-border" />}
                  <span
                    className={cn(
                      'absolute left-0 top-0 flex h-8 w-8 items-center justify-center rounded-full border text-sm font-semibold',
                      done
                        ? 'border-emerald-600 bg-emerald-600 text-white'
                        : step.id === open
                          ? 'border-primary bg-primary text-primary-foreground'
                          : 'bg-background text-muted-foreground',
                    )}
                  >
                    {done ? <Check className="h-4 w-4" aria-label="Approved" /> : index + 1}
                  </span>
                  <button
                    type="button"
                    aria-expanded={step.id === open}
                    onClick={() => setActive(step.id)}
                    className="block h-8 text-left font-semibold"
                  >
                    {TITLES[step.kind]}
                    <span className="ml-2 font-normal text-muted-foreground">{step.title}</span>
                  </button>
                  {step.id === open && (
                    <div className="mt-2">
                      <StepPanel
                        runKey={draftKey(step.id)}
                        helper={helper.data}
                        onResume={() => resume(target(step.id))}
                        kind={step.kind}
                        provider={providerOf(step.kind, draftOf(step.id), savedOf(step.id))}
                        saved={savedOf(step.id)}
                        draft={draftOf(step.id)}
                        saving={change.isPending && change.variables?.stepId === step.id}
                        imports={importsFor(
                          step,
                          work,
                          prompts.data ?? [],
                          steps.slice(0, index).map((each) => ({ ...each, saved: savedOf(each.id) })),
                          (name) => workImageUrl(tenantId, workId, name),
                        )}
                        onDraft={(draft) => setDraft(step.id, draft)}
                        onGenerate={() => send(step)}
                        onApprove={(messageId) =>
                          change.mutate({
                            stepId: step.id,
                            action: () => approveMessage(tenantId, workId, messageId),
                          })
                        }
                        onNext={next ? () => setActive(next.id) : null}
                      />
                    </div>
                  )}
                </li>
              );
            })}
          </ol>
        </>
      )}
    </div>
  );
}

function StepPanel({
  runKey,
  helper,
  onResume,
  saving,
  ...chat
}: {
  runKey: string;
  helper: HelperStatus | undefined;
  onResume: () => void;
  saving: boolean;
  kind: StepKind;
  provider: ProviderId;
  saved: SavedMessage[];
  draft: Draft;
  imports: Imports;
  onDraft: (draft: Draft) => void;
  onGenerate: () => void;
  onApprove: (messageId: string) => void;
  onNext: (() => void) | null;
}) {
  const run = useRunState(runKey);
  const real = chat.kind === 'TEXT';
  const ready = helper?.state === 'ready';
  // A run left behind by a reload is collected as soon as the helper answers.
  useEffect(() => {
    if (real && ready) onResume();
  }, [real, ready, runKey]); // eslint-disable-line react-hooks/exhaustive-deps

  let blocked: string | null = null;
  if (real) {
    if (helper?.state !== 'ready') {
      blocked = 'The helper is not connected';
    } else {
      const model = helper.providers.find((each) => each.id === chat.provider);
      if (!model?.ready) blocked = model?.reason ?? `${PROVIDERS[chat.provider].name} is not available`;
    }
  }

  return (
    <div className="space-y-2">
      {run.error && (
        <p role="alert" className="text-sm text-destructive">
          {run.error}
        </p>
      )}
      <StepChat
        {...chat}
        sample={!real}
        busy={saving || run.running}
        partial={run.partial}
        blocked={blocked}
        onStop={run.running ? () => stopRun(runKey) : null}
      />
    </div>
  );
}

/** Says what is wrong with the helper on this computer, if anything. */
function HelperNotice({
  status,
  onRetry,
}: {
  status: HelperStatus | undefined;
  onRetry: () => void;
}) {
  const [key, setKey] = useState('');
  if (!status) return null;
  if (status.state === 'ready') {
    return status.update ? (
      <p className="text-sm text-muted-foreground">An update to the helper is available.</p>
    ) : null;
  }
  return (
    <div role="alert" className="space-y-2 rounded-lg border bg-muted p-4 text-sm">
      <p className="font-medium">
        {status.state === 'down' && 'The helper is not running on this computer.'}
        {status.state === 'old' && 'Update the helper on this computer to generate.'}
        {status.state === 'unpaired' && 'Paste the pairing key the helper printed when it started.'}
      </p>
      {status.state === 'down' && (
        <p>
          Start it from the project folder with <code>node helper/server.js</code>.
        </p>
      )}
      <form
        className="flex flex-wrap gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          if (status.state === 'unpaired') savePairingKey(key);
          onRetry();
        }}
      >
        {status.state === 'unpaired' && (
          <input
            aria-label="Pairing key"
            value={key}
            onChange={(event) => setKey(event.target.value)}
            className="h-9 w-64 rounded-md border border-input bg-background px-3"
          />
        )}
        <Button type="submit" size="sm">
          {status.state === 'unpaired' ? 'Pair' : 'Check again'}
        </Button>
      </form>
    </div>
  );
}

/** What this step can bring in: from the client, from earlier steps and from the saved prompts. */
function importsFor(
  step: Step,
  work: WorkDetail,
  prompts: Prompt[],
  earlier: (Step & { saved: SavedMessage[] })[],
  imageUrl: (name: string) => string,
): Imports {
  const details = work.businessDetails ?? '';
  const approved = (kind: StepKind) =>
    earlier.flatMap((each) => {
      const message = each.kind === kind ? approvedMessage(each.saved) : undefined;
      return message ? [{ step: each, message }] : [];
    });
  const texts = approved('TEXT').map(({ step: each, message }) => ({
    key: message.id,
    label: `Approved text: ${each.title}`,
    text: message.content,
  }));
  const pictures = approved('IMAGE').map(({ step: each, message }) => ({
    key: message.id,
    label: `Approved image: ${each.title}`,
    image: message.content,
  }));
  const actions = [
    { label: 'Import approved text', blocks: texts },
    ...(step.kind === 'VIDEO' ? [{ label: 'Import approved image', blocks: pictures }] : []),
    {
      label: 'Import client details',
      blocks: details ? [{ key: 'details', label: 'Client details', text: details }] : [],
    },
    {
      label: 'Add client images',
      blocks: work.images.map((name, index) => ({
        key: name,
        label: `Client image ${index + 1}`,
        image: imageUrl(name),
      })),
    },
  ];
  const approvedText = texts.map((each) => each.text).join('\n\n');
  return {
    actions: actions.filter((action) => action.blocks.length > 0),
    prompts: prompts
      .filter((prompt) => prompt.kind === step.kind || prompt.kind === 'ANY')
      .map((prompt) => ({
        prompt,
        block: {
          key: prompt.id,
          label: prompt.name,
          text: fillPrompt(prompt.body, {
            businessDetails: details,
            language: work.language,
            approvedText,
          }),
        },
      })),
  };
}
