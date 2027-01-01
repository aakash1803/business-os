import { queryOptions } from '@tanstack/react-query';
import type { ProviderId } from '@/features/ai/providers';

/** The helper runs on the same computer as the browser. */
const HELPER_URL = 'http://127.0.0.1:9123';
/** Older helpers cannot be talked to. */
const MIN_PROTOCOL = 1;
const LATEST_VERSION = '0.1.0';
const KEY = 'ai.helperKey';

export const savePairingKey = (key: string) => localStorage.setItem(KEY, key.trim());

export class HelperError extends Error {
  /** 0 when the helper could not be reached at all. */
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

async function helperFetch(path: string, init?: RequestInit): Promise<Response> {
  let response: Response;
  try {
    response = await fetch(`${HELPER_URL}${path}`, {
      ...init,
      headers: { authorization: `Bearer ${localStorage.getItem(KEY) ?? ''}` },
    });
  } catch {
    throw new HelperError(0, 'The helper is not running on this computer');
  }
  if (!response.ok) {
    const body = (await response.json().catch(() => null)) as { message?: string } | null;
    throw new HelperError(response.status, body?.message ?? 'The helper refused the request');
  }
  return response;
}

export type HelperStatus =
  | { state: 'down' | 'unpaired' | 'old' }
  | {
      state: 'ready';
      update: boolean;
      providers: { id: ProviderId; ready: boolean; reason?: string }[];
    };

async function helperStatus(): Promise<HelperStatus> {
  try {
    const health = (await (await helperFetch('/health')).json()) as {
      version: string;
      protocol: number;
    };
    if (health.protocol < MIN_PROTOCOL) return { state: 'old' };
    const providers = await (await helperFetch('/providers')).json();
    return { state: 'ready', update: health.version < LATEST_VERSION, providers };
  } catch (error) {
    if (error instanceof HelperError && error.status === 401) return { state: 'unpaired' };
    return { state: 'down' };
  }
}

export const helperStatusQueryOptions = queryOptions({
  queryKey: ['ai-helper'] as const,
  queryFn: helperStatus,
  retry: false,
  staleTime: 30_000,
});

export interface RunRequest {
  provider: ProviderId;
  sessionKey: string;
  sessionId: string | null;
  prompt: string;
  history: string;
  images: { mediaType: string; data: string }[];
}

export async function startRun(request: RunRequest): Promise<string> {
  const response = await helperFetch('/runs', { method: 'POST', body: JSON.stringify(request) });
  return ((await response.json()) as { runId: string }).runId;
}

/** Follows a run to its end, reporting the text as it arrives. */
export async function followRun(
  runId: string,
  onText: (added: string) => void,
): Promise<{ text: string; sessionId: string | null }> {
  const response = await helperFetch(`/runs/${runId}/events`);
  const reader = response.body!.pipeThrough(new TextDecoderStream()).getReader();
  let rest = '';
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    const lines = (rest + value).split('\n');
    rest = lines.pop() ?? '';
    for (const line of lines) {
      const event = JSON.parse(line);
      if (event.type === 'delta') onText(event.text);
      if (event.type === 'done') return { text: event.text, sessionId: event.sessionId };
      if (event.type === 'error') throw new HelperError(422, event.message);
    }
  }
  throw new HelperError(0, 'The connection to the helper was lost');
}

export const cancelRun = (runId: string) =>
  helperFetch(`/runs/${runId}/cancel`, { method: 'POST' });

export const deleteRun = (runId: string) => helperFetch(`/runs/${runId}`, { method: 'DELETE' });
