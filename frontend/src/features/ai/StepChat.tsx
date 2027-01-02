import { ArrowUp, Check, Copy, Film, Loader2, Plus, X } from 'lucide-react';
import { Fragment, useState } from 'react';
import { Button } from '@/components/ui/button';
import { KIND_LABELS, type Prompt, type SavedMessage, type StepKind } from '@/features/ai/ai-api';
import { ProviderMenu, PROVIDERS, type ProviderId } from '@/features/ai/providers';
import { approvedMessage, type Block, type Draft } from '@/features/ai/step-state';
import { cn } from '@/lib/utils';

export interface Imports {
  /** Buttons that add blocks; one with nothing to add is not listed. */
  actions: { label: string; blocks: Block[] }[];
  prompts: { prompt: Prompt; block: Block }[];
}

export function StepChat({
  kind,
  provider,
  saved,
  draft,
  busy,
  imports,
  onDraft,
  onGenerate,
  onApprove,
  onNext,
  sample,
  partial,
  blocked,
  onStop,
}: {
  kind: StepKind;
  provider: ProviderId;
  saved: SavedMessage[];
  draft: Draft;
  busy: boolean;
  imports: Imports;
  onDraft: (draft: Draft) => void;
  onGenerate: () => void;
  onApprove: (messageId: string) => void;
  onNext: (() => void) | null;
  /** This step still answers with placeholders. */
  sample: boolean;
  /** The answer as far as it has arrived. */
  partial: string;
  /** Why nothing can be sent just now. */
  blocked: string | null;
  onStop: (() => void) | null;
}) {
  const [showPrompts, setShowPrompts] = useState(false);
  const { theme, name } = PROVIDERS[provider];
  const latest = [...saved].reverse().find((message) => message.role === 'REPLY');
  const approved = approvedMessage(saved);
  const canSend = !busy && !blocked && (draft.text.trim() !== '' || draft.blocks.length > 0);

  function add(blocks: Block[]) {
    const fresh = blocks.filter((block) => !draft.blocks.some((each) => each.key === block.key));
    onDraft({ ...draft, blocks: [...draft.blocks, ...fresh] });
  }

  const button = cn(
    'flex items-center gap-1 rounded-full border px-3 py-1 text-xs font-medium',
    theme.menu,
  );

  return (
    <div className={cn('overflow-hidden rounded-2xl border', theme.frame)}>
      <div className="flex items-center justify-between gap-2 px-4 py-3">
        <span className={cn('text-xs', theme.muted)}>
          {blocked ?? (sample ? 'Sample responses only' : '')}
        </span>
        <ProviderMenu
          value={provider}
          disabled={busy}
          onChange={(next) => onDraft({ ...draft, provider: next })}
        />
      </div>

      <div className="h-96 space-y-4 overflow-y-auto px-4" aria-live="polite">
        {saved.length === 0 && (
          <p className={cn('pt-32 text-center text-lg', theme.muted, theme.reply)}>
            What shall we make with {name}?
          </p>
        )}
        {saved.map((message, index) => (
          <Fragment key={message.id}>
            {index > 0 && saved[index - 1].provider !== message.provider && (
              <Note provider={message.provider} />
            )}
            <Bubble kind={kind} message={message} sent={theme.sent} />
          </Fragment>
        ))}
        {latest && latest.provider !== provider && <Note provider={provider} />}
        {partial && <p className={cn('whitespace-pre-wrap text-sm', theme.reply)}>{partial}</p>}
        {busy && (
          <p role="status" className={cn('flex items-center gap-2 text-sm', theme.muted)}>
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            {name} is working...
            {onStop && (
              <button type="button" className="underline" onClick={onStop}>
                Stop
              </button>
            )}
          </p>
        )}
      </div>

      <div className="space-y-2 p-4">
        <div className="flex flex-wrap gap-2">
          {imports.actions.map((action) => (
            <button key={action.label} type="button" className={button} onClick={() => add(action.blocks)}>
              <Plus className="h-3 w-3" aria-hidden="true" />
              {action.label}
            </button>
          ))}
          {imports.prompts.length > 0 && (
            <button
              type="button"
              className={button}
              aria-expanded={showPrompts}
              onClick={() => setShowPrompts(!showPrompts)}
            >
              <Plus className="h-3 w-3" aria-hidden="true" />
              Add prompt
            </button>
          )}
        </div>
        {showPrompts && (
          <div className="flex flex-wrap gap-2">
            {imports.prompts.map(({ prompt, block }) => (
              <button
                key={prompt.id}
                type="button"
                className={button}
                onClick={() => {
                  add([block]);
                  setShowPrompts(false);
                }}
              >
                {prompt.name}
              </button>
            ))}
          </div>
        )}
        <div className={cn('space-y-2 border p-3', theme.composer)}>
          {draft.blocks.length > 0 && (
            <ul aria-label="Added to this message" className="max-h-44 space-y-2 overflow-y-auto">
              {draft.blocks.map((block) => (
                <li key={block.key} className={cn('flex gap-3 border p-2 text-sm', theme.chip)}>
                  {block.image && (
                    <img src={block.image} alt={block.label} className="h-14 w-14 rounded object-cover" />
                  )}
                  <div className="min-w-0 flex-1">
                    <p className={cn('text-xs font-semibold', theme.muted)}>{block.label}</p>
                    {block.text && <p className="whitespace-pre-wrap">{block.text}</p>}
                  </div>
                  <button
                    type="button"
                    aria-label={`Remove ${block.label}`}
                    className="self-start"
                    onClick={() =>
                      onDraft({ ...draft, blocks: draft.blocks.filter((each) => each !== block) })
                    }
                  >
                    <X className="h-4 w-4" aria-hidden="true" />
                  </button>
                </li>
              ))}
            </ul>
          )}
          <div className="flex items-end gap-2">
            <textarea
              rows={2}
              aria-label="Your own text"
              value={draft.text}
              onChange={(event) => onDraft({ ...draft, text: event.target.value })}
              placeholder={latest ? 'Ask for a change' : 'Add your own instructions'}
              className="flex-1 resize-none bg-transparent text-sm outline-none"
            />
            <button
              type="button"
              aria-label="Generate"
              title="Generate"
              disabled={!canSend}
              onClick={onGenerate}
              className={cn('flex h-9 w-9 shrink-0 items-center justify-center disabled:opacity-40', theme.send)}
            >
              <ArrowUp className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
        <div className="flex justify-end gap-2">
          <Button
            type="button"
            className="bg-emerald-600 text-white hover:bg-emerald-700"
            disabled={!latest || busy || latest.approved}
            onClick={() => latest && onApprove(latest.id)}
          >
            <Check className="h-4 w-4" aria-hidden="true" />
            {latest?.approved ? 'Approved' : 'Approve'}
          </Button>
          {onNext && (
            <button
              type="button"
              disabled={!approved}
              onClick={onNext}
              className={cn('rounded-md border px-4 text-sm font-medium disabled:opacity-40', theme.menu)}
              title={`Move on from ${KIND_LABELS[kind].toLowerCase()}`}
            >
              Next
            </button>
          )}
        </div>
      </div>
    </div>
  );
}

function Note({ provider }: { provider: string }) {
  const name = PROVIDERS[provider as ProviderId]?.name ?? provider;
  return <p className="text-center text-xs opacity-60">New session with {name}</p>;
}

function Bubble({ kind, message, sent }: { kind: StepKind; message: SavedMessage; sent: string }) {
  if (message.role === 'SENT') {
    return (
      <div className={cn('ml-auto w-fit max-w-[80%] space-y-1 px-4 py-2 text-sm', sent)}>
        {message.blocks.length > 0 && (
          <p className="text-xs opacity-60">
            Attached: {message.blocks.map((block) => block.label).join(', ')}
          </p>
        )}
        {message.content && <p className="whitespace-pre-wrap">{message.content}</p>}
      </div>
    );
  }
  const provider = PROVIDERS[message.provider as ProviderId];
  return (
    <div className={cn('space-y-1 text-sm', provider?.theme.reply)}>
      <p className="font-sans text-xs opacity-60">
        {provider?.name ?? message.provider}
        {message.approved && <span className="ml-2 font-semibold text-emerald-600">Final</span>}
      </p>
      <Result kind={kind} content={message.content} />
      {kind === 'TEXT' && <CopyButton text={message.content} />}
    </div>
  );
}

function CopyButton({ text }: { text: string }) {
  const [state, setState] = useState<'idle' | 'copied' | 'failed'>('idle');
  const Icon = state === 'copied' ? Check : Copy;

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
      setState('copied');
    } catch {
      setState('failed');
    }
    setTimeout(() => setState('idle'), 2000);
  }

  return (
    <button
      type="button"
      onClick={() => void copy()}
      className="flex items-center gap-1 rounded-md py-1 font-sans text-xs opacity-60 hover:opacity-100"
    >
      <Icon className="h-3.5 w-3.5" aria-hidden="true" />
      <span aria-live="polite">
        {state === 'copied' ? 'Copied' : state === 'failed' ? 'Could not copy' : 'Copy'}
      </span>
    </button>
  );
}

function Result({ kind, content }: { kind: StepKind; content: string }) {
  if (kind === 'TEXT') return <p className="whitespace-pre-wrap">{content}</p>;
  if (kind === 'IMAGE') {
    return <img src={content} alt="Generated result" className="max-h-64 rounded-xl" />;
  }
  return (
    <div className="flex h-40 w-64 flex-col items-center justify-center gap-2 rounded-xl border border-current/20">
      <Film className="h-8 w-8" aria-hidden="true" />
      {content}
    </div>
  );
}
