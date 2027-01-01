import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Check } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import {
  aiHistoryQueryOptions,
  aiKeys,
  approveMessage,
  promptsQueryOptions,
  saveExchange,
  type Prompt,
  type SavedMessage,
  type StepKind,
} from '@/features/ai/ai-api';
import {
  approvedMessage,
  EMPTY_DRAFT,
  providerOf,
  sampleReply,
  type Draft,
} from '@/features/ai/step-state';
import { StepChat, type Imports } from '@/features/ai/StepChat';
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

  function generate(step: Step) {
    const draft = draftOf(step.id);
    const saved = savedOf(step.id);
    const attempt = saved.filter((message) => message.role === 'REPLY').length + 1;
    change.mutate({
      stepId: step.id,
      action: async () => {
        await saveExchange(tenantId, workId, {
          stepId: step.id,
          provider: providerOf(step.kind, draft, saved),
          text: draft.text.trim(),
          blocks: draft.blocks,
          reply: sampleReply(step.kind, attempt),
        });
        // Only once it is saved, so that a failure leaves everything typed.
        drafts.delete(draftKey(step.id));
      },
    });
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
                      <StepChat
                        kind={step.kind}
                        provider={providerOf(step.kind, draftOf(step.id), savedOf(step.id))}
                        saved={savedOf(step.id)}
                        draft={draftOf(step.id)}
                        busy={change.isPending && change.variables?.stepId === step.id}
                        imports={importsFor(
                          step,
                          work,
                          prompts.data ?? [],
                          steps.slice(0, index).map((each) => ({ ...each, saved: savedOf(each.id) })),
                          (name) => workImageUrl(tenantId, workId, name),
                        )}
                        onDraft={(draft) => setDraft(step.id, draft)}
                        onGenerate={() => generate(step)}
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
