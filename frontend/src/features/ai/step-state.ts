import type { SavedMessage, StepKind } from '@/features/ai/ai-api';
import { DEFAULT_PROVIDER, PROVIDERS, type ProviderId } from '@/features/ai/providers';

/** Something imported into a message: client details, a picture or a saved prompt. */
export interface Block {
  /** Stops the same thing being added twice. */
  key: string;
  label: string;
  text?: string;
  image?: string;
}

/** What has been typed and picked but not sent yet. */
export interface Draft {
  /** Null until a model is chosen by hand. */
  provider: ProviderId | null;
  text: string;
  blocks: Block[];
}

export const EMPTY_DRAFT: Draft = { provider: null, text: '', blocks: [] };

/** The model chosen now, else the one last used for this step, else the step's default. */
export function providerOf(kind: StepKind, draft: Draft, saved: SavedMessage[]): ProviderId {
  const last = saved[saved.length - 1]?.provider;
  return (
    draft.provider ??
    (last && last in PROVIDERS ? (last as ProviderId) : DEFAULT_PROVIDER[kind])
  );
}

export const approvedMessage = (saved: SavedMessage[]) => saved.find((message) => message.approved);

const SAMPLE_IMAGE = `data:image/svg+xml,${encodeURIComponent(
  '<svg xmlns="http://www.w3.org/2000/svg" width="480" height="320"><rect width="100%" height="100%" fill="#cbd5e1"/><text x="50%" y="50%" text-anchor="middle" font-family="sans-serif" font-size="28" fill="#334155">Sample image</text></svg>',
)}`;

/** Stands in for the model until the local helper exists. Images are kept as their address. */
export function sampleReply(kind: StepKind, attempt: number): string {
  if (kind === 'IMAGE') return SAMPLE_IMAGE;
  if (kind === 'VIDEO') return 'Sample video';
  return `Sample response ${attempt}. No AI was called: the real answer will appear here once the local helper is connected.`;
}
