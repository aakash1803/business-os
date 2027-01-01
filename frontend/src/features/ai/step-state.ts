import type { StepKind } from '@/features/ai/ai-api';
import { DEFAULT_PROVIDER, type ProviderId } from '@/features/ai/providers';

/** Something imported into a message: client details, a picture or a saved prompt. */
export interface Block {
  /** Stops the same thing being added twice. */
  key: string;
  label: string;
  text?: string;
  image?: string;
  /** Already part of this session, so a follow-up does not send it again. */
  sent: boolean;
}

export type Output =
  | { type: 'text'; text: string }
  | { type: 'image'; src: string }
  | { type: 'video' };

export type Message =
  | { id: number; role: 'sent'; text: string; blocks: Block[] }
  | { id: number; role: 'reply'; provider: ProviderId; output: Output }
  | { id: number; role: 'note'; text: string };

export interface StepState {
  provider: ProviderId;
  blocks: Block[];
  draft: string;
  messages: Message[];
  approvedId: number | null;
  busy: boolean;
}

export const newStep = (kind: StepKind): StepState => ({
  provider: DEFAULT_PROVIDER[kind],
  blocks: [],
  draft: '',
  messages: [],
  approvedId: null,
  busy: false,
});

export function approvedOutput(state: StepState | undefined): Output | null {
  const found = state?.messages.find((message) => message.id === state.approvedId);
  return found?.role === 'reply' ? found.output : null;
}

const SAMPLE_IMAGE = `data:image/svg+xml,${encodeURIComponent(
  '<svg xmlns="http://www.w3.org/2000/svg" width="480" height="320"><rect width="100%" height="100%" fill="#cbd5e1"/><text x="50%" y="50%" text-anchor="middle" font-family="sans-serif" font-size="28" fill="#334155">Sample image</text></svg>',
)}`;

/** Stands in for the model until the local helper exists. */
export function sampleOutput(kind: StepKind, attempt: number): Output {
  if (kind === 'IMAGE') return { type: 'image', src: SAMPLE_IMAGE };
  if (kind === 'VIDEO') return { type: 'video' };
  return {
    type: 'text',
    text: `Sample response ${attempt}. No AI was called: the real answer will appear here once the local helper is connected.`,
  };
}
