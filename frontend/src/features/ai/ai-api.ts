import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export type StepKind = 'TEXT' | 'IMAGE' | 'VIDEO';
export type PromptKind = StepKind | 'ANY';

export const KIND_LABELS: Record<PromptKind, string> = {
  TEXT: 'Text',
  IMAGE: 'Image',
  VIDEO: 'Video',
  ANY: 'Any step',
};

export interface Prompt {
  id: string;
  name: string;
  kind: PromptKind;
  body: string;
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/prompts`;
const one = (tenantId: string, id: string) => `${base(tenantId)}/${encodeURIComponent(id)}`;

export const promptsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  queryOptions({
    queryKey: ['prompts', userSub ?? null, tenantId] as const,
    queryFn: () => apiFetch<Prompt[]>(base(tenantId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

/** No id adds a new prompt. */
export const savePrompt = (tenantId: string, id: string | null, prompt: Omit<Prompt, 'id'>) =>
  apiFetch<void>(id ? one(tenantId, id) : base(tenantId), {
    method: id ? 'PUT' : 'POST',
    body: JSON.stringify(prompt),
  });

export const deletePrompt = (tenantId: string, id: string) =>
  apiFetch<void>(one(tenantId, id), { method: 'DELETE' });

export interface SavedMessage {
  id: string;
  stepId: string;
  role: 'SENT' | 'REPLY';
  provider: string;
  content: string;
  blocks: { key: string; label: string; text?: string | null; image?: string | null }[];
  approved: boolean;
}

export interface AiProgress {
  workId: string;
  approvedStepIds: string[];
}

const history = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/ai`;
const workHistory = (tenantId: string, workId: string) =>
  `${history(tenantId)}/${encodeURIComponent(workId)}`;

export const aiKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['ai', userSub ?? null, tenantId] as const,
};

/** Which works have a conversation, and what is approved in each. */
export const aiProgressQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  queryOptions({
    queryKey: [...aiKeys.all(userSub, tenantId), 'progress'] as const,
    queryFn: () => apiFetch<AiProgress[]>(history(tenantId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

export const aiHistoryQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  workId: string,
) =>
  queryOptions({
    queryKey: [...aiKeys.all(userSub, tenantId), 'work', workId] as const,
    queryFn: () => apiFetch<SavedMessage[]>(workHistory(tenantId, workId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

export const saveExchange = (
  tenantId: string,
  workId: string,
  exchange: {
    stepId: string;
    provider: string;
    text: string;
    blocks: SavedMessage['blocks'];
    reply: string;
    sessionId?: string | null;
  },
) =>
  apiFetch<void>(`${workHistory(tenantId, workId)}/messages`, {
    method: 'POST',
    body: JSON.stringify(exchange),
  });

export const approveMessage = (tenantId: string, workId: string, messageId: string) =>
  apiFetch<void>(
    `${workHistory(tenantId, workId)}/messages/${encodeURIComponent(messageId)}/approve`,
    { method: 'PUT' },
  );

/** This person's tool session for each model used on the work. */
export const aiSessionsQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  workId: string,
) =>
  queryOptions({
    queryKey: [...aiKeys.all(userSub, tenantId), 'sessions', workId] as const,
    queryFn: () =>
      apiFetch<{ provider: string; sessionId: string }[]>(
        `${workHistory(tenantId, workId)}/sessions`,
      ),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
