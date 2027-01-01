import { useSyncExternalStore } from 'react';
import { saveExchange, type SavedMessage } from '@/features/ai/ai-api';
import {
  cancelRun,
  deleteRun,
  followRun,
  HelperError,
  startRun,
  type RunRequest,
} from '@/features/ai/helper-client';
import { getErrorMessage } from '@/lib/errors';

/**
 * Generations in progress. They live outside the page, so that leaving it does not stop them, and
 * are noted in the browser, so that a reload can collect the result from the helper.
 */
interface Pending {
  runId: string;
  provider: string;
  text: string;
  blocks: SavedMessage['blocks'];
}

export interface RunState {
  running: boolean;
  partial: string;
  error: string | null;
}

interface Target {
  /** Person, work and service. */
  key: string;
  tenantId: string;
  workId: string;
  stepId: string;
  onSaved: () => Promise<unknown>;
}

const IDLE: RunState = { running: false, partial: '', error: null };
const states = new Map<string, RunState>();
const listeners = new Set<() => void>();
const storageKey = (key: string) => `ai.pending.${key}`;

function set(key: string, state: RunState) {
  states.set(key, state);
  listeners.forEach((listener) => listener());
}

const subscribe = (listener: () => void) => {
  listeners.add(listener);
  return () => void listeners.delete(listener);
};

export function useRunState(key: string): RunState {
  return useSyncExternalStore(
    subscribe,
    () => states.get(key) ?? IDLE,
    () => IDLE,
  );
}

function pendingOf(key: string): Pending | null {
  const stored = localStorage.getItem(storageKey(key));
  return stored ? (JSON.parse(stored) as Pending) : null;
}

async function collect(target: Target, pending: Pending) {
  const { key } = target;
  set(key, { running: true, partial: '', error: null });
  try {
    const result = await followRun(pending.runId, (added) => {
      const state = states.get(key)!;
      set(key, { ...state, partial: state.partial + added });
    });
    await saveExchange(target.tenantId, target.workId, {
      stepId: target.stepId,
      provider: pending.provider,
      text: pending.text,
      blocks: pending.blocks,
      reply: result.text,
      sessionId: result.sessionId,
    });
    localStorage.removeItem(storageKey(key));
    await target.onSaved();
    set(key, IDLE);
    await deleteRun(pending.runId).catch(() => {});
  } catch (error) {
    // Anything but a lost connection or a failed save ends the run for good.
    if (error instanceof HelperError && error.status !== 0) {
      localStorage.removeItem(storageKey(key));
      await deleteRun(pending.runId).catch(() => {});
    }
    set(key, {
      running: false,
      partial: '',
      error: getErrorMessage(error, error instanceof Error ? error.message : 'Unable to generate.'),
    });
    throw error;
  }
}

/** Starts a run and sees it through. Resolves once the answer is saved. */
export async function generate(
  target: Target,
  prepare: () => Promise<RunRequest>,
  message: { text: string; blocks: SavedMessage['blocks'] },
) {
  set(target.key, { running: true, partial: '', error: null });
  let pending: Pending;
  try {
    const request = await prepare();
    pending = { runId: await startRun(request), provider: request.provider, ...message };
  } catch (error) {
    set(target.key, {
      running: false,
      partial: '',
      error: error instanceof Error ? error.message : 'Unable to generate.',
    });
    throw error;
  }
  localStorage.setItem(storageKey(target.key), JSON.stringify(pending));
  await collect(target, pending);
}

/** Collects a run that was left unfinished, if there is one. */
export function resume(target: Target) {
  const pending = pendingOf(target.key);
  if (pending && !states.get(target.key)?.running) {
    void collect(target, pending).catch(() => {});
  }
}

export function stopRun(key: string) {
  const pending = pendingOf(key);
  if (pending) void cancelRun(pending.runId).catch(() => {});
}
