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
