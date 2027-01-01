import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Check } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { promptsQueryOptions, type Prompt, type StepKind } from '@/features/ai/ai-api';
import { PROVIDERS, type ProviderId } from '@/features/ai/providers';
import {
  approvedOutput,
  newStep,
  sampleOutput,
  type StepState,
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
  const query = useQuery(workDetailQueryOptions(userSub, tenantId, workId));
  const prompts = useQuery(promptsQueryOptions(userSub, tenantId));
  const [states, setStates] = useState<Record<string, StepState>>({});
  const [active, setActive] = useState<string | null>(null);
  const timers = useRef<number[]>([]);
  const nextId = useRef(1);
  useEffect(() => () => timers.current.forEach(clearTimeout), []);

  const work = query.data;
  const failed = query.error ?? prompts.error;
  const steps: Step[] = ORDER.flatMap((kind) =>
    (work?.services ?? [])
      .filter((service) => service.type === kind)
      .map((service) => ({ id: service.id, kind, title: service.title })),
  );
  const open = active ?? steps[0]?.id;
  const stateOf = (step: Step) => states[step.id] ?? newStep(step.kind);
  const set = (step: Step, state: StepState) =>
    setStates((current) => ({ ...current, [step.id]: state }));

  function changeProvider(step: Step, provider: ProviderId) {
    const state = stateOf(step);
    set(step, {
      ...state,
      provider,
      // A new session knows nothing, so everything is sent again.
      blocks: state.blocks.map((block) => ({ ...block, sent: false })),
      messages: state.messages.length
        ? [
            ...state.messages,
            { id: nextId.current++, role: 'note', text: `New session with ${PROVIDERS[provider].name}` },
          ]
        : state.messages,
    });
  }

  function generate(step: Step) {
    const state = stateOf(step);
    const attempt = state.messages.filter((message) => message.role === 'reply').length + 1;
    const sent = {
      id: nextId.current++,
      role: 'sent' as const,
      text: state.draft.trim(),
      blocks: state.blocks.filter((block) => !block.sent),
    };
    set(step, {
      ...state,
      draft: '',
      busy: true,
      blocks: state.blocks.map((block) => ({ ...block, sent: true })),
      messages: [...state.messages, sent],
    });
    const replyId = nextId.current++;
    timers.current.push(
      window.setTimeout(() => {
        setStates((current) => {
          const latest = current[step.id];
          return {
            ...current,
            [step.id]: {
              ...latest,
              busy: false,
              messages: [
                ...latest.messages,
                {
                  id: replyId,
                  role: 'reply',
                  provider: latest.provider,
                  output: sampleOutput(step.kind, attempt),
                },
              ],
            },
          };
        });
      }, 1500),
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
      {!work ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading...
          </p>
        )
      ) : (
        <>
          <div>
            <h1 className="text-2xl font-bold tracking-tight">{work.card.title}</h1>
            <p className="text-sm text-muted-foreground">
              {work.card.phone} · Results are not saved yet and are lost when you leave this page.
            </p>
          </div>
          {steps.length === 0 && (
            <p className="text-sm text-muted-foreground">Nothing in this work is made with AI.</p>
          )}
          <ol>
            {steps.map((step, index) => {
              const state = stateOf(step);
              const done = state.approvedId !== null;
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
                        state={state}
                        imports={importsFor(
                          step,
                          work,
                          prompts.data ?? [],
                          steps.slice(0, index).map((each) => ({ ...each, state: stateOf(each) })),
                          (name) => workImageUrl(tenantId, workId, name),
                        )}
                        onChange={(changed) => set(step, changed)}
                        onProvider={(provider) => changeProvider(step, provider)}
                        onGenerate={() => generate(step)}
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
  earlier: (Step & { state: StepState })[],
  imageUrl: (name: string) => string,
): Imports {
  const details = work.businessDetails ?? '';
  const texts = earlier.flatMap((each) => {
    const output = approvedOutput(each.state);
    return output?.type === 'text'
      ? [{ key: `${each.id}-${each.state.approvedId}`, label: `Approved text: ${each.title}`, text: output.text }]
      : [];
  });
  const pictures = earlier.flatMap((each) => {
    const output = approvedOutput(each.state);
    return output?.type === 'image'
      ? [{ key: `${each.id}-${each.state.approvedId}`, label: `Approved image: ${each.title}`, image: output.src }]
      : [];
  });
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
