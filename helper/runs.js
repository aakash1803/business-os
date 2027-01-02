import { randomUUID } from 'node:crypto';
import { mkdir, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { createInterface } from 'node:readline';
import { start, stop } from './tool.js';

const TIMEOUT_MS = 10 * 60 * 1000;
const KEEP_MS = 24 * 60 * 60 * 1000;

/** Runs of the AI tools, kept until the app says it has saved the result. */
export function createRuns(home) {
  const runs = new Map();
  const busy = new Set();

  function publish(run, event) {
    run.events.push(event);
    for (const listener of run.listeners) listener(event);
  }

  function finish(run, event) {
    if (run.finished) return;
    run.finished = true;
    busy.delete(run.key);
    publish(run, event);
    setTimeout(() => runs.delete(run.id), KEEP_MS).unref();
  }

  async function create(provider, { sessionKey, sessionId, prompt, history, images }) {
    const key = `${provider.id}-${sessionKey}`;
    if (busy.has(key)) throw Object.assign(new Error('This work is already generating'), { status: 409 });
    busy.add(key);
    try {
      // A session is tied to its folder, so each work and model keeps its own.
      const folder = join(home, 'sessions', key);
      await mkdir(folder, { recursive: true });
      const marker = join(folder, 'session-id');
      const known = await readFile(marker, 'utf8').catch(() => null);
      const resume = sessionId && sessionId === known ? sessionId : null;
      // A session from another computer is not here, so the saved conversation is sent instead.
      const full =
        !resume && history
          ? `Our conversation so far, for context:\n${history}\n\nNow:\n${prompt}`
          : prompt;
      const built = provider.build({ prompt: full, images, sessionId: resume });

      const files = Object.entries(built.files ?? {}).map(([name, content]) => [join(folder, name), content]);
      for (const [path, content] of files) await writeFile(path, content);
      // What was sent is not left on the disk.
      const tidy = () => files.forEach(([path]) => rm(path, { force: true }).catch(() => {}));
      const parse = built.parse ?? provider.parse;
      const run = { id: randomUUID(), key, events: [], listeners: new Set(), finished: false };
      runs.set(run.id, run);
      const child = start(provider.command, built.args, folder, provider.viaShell, built.env);
      run.child = child;
      let session = built.sessionId;
      let result = null;
      let failure = null;
      let errorText = '';
      const timer = setTimeout(() => {
        failure = 'It took too long and was stopped';
        stop(child);
      }, TIMEOUT_MS);

      createInterface({ input: child.stdout }).on('line', (line) => {
        let event;
        try {
          event = parse(line);
        } catch {
          return; // Not a line of the expected output.
        }
        if (event?.type === 'delta') publish(run, event);
        else if (event?.type === 'session') session = event.sessionId;
        else if (event?.type === 'result') {
          result = event.text;
          session = event.sessionId ?? session;
        }
        else if (event?.type === 'error') failure = event.message;
      });
      child.stderr.on('data', (data) => (errorText = (errorText + data).slice(-500)));
      child.on('error', () => {
        clearTimeout(timer);
        tidy();
        finish(run, { type: 'error', message: 'Unable to start the tool on this computer' });
      });
      child.on('close', async (code) => {
        clearTimeout(timer);
        tidy();
        if (run.cancelled) return finish(run, { type: 'error', message: 'Stopped' });
        if (failure || result === null) {
          return finish(run, {
            type: 'error',
            message: failure ?? (errorText.trim() || `The tool stopped (code ${code})`),
          });
        }
        if (session) await writeFile(marker, session).catch(() => {});
        finish(run, { type: 'done', text: result, sessionId: session });
      });
      child.stdin.on('error', () => {});
      child.stdin.end(built.input);
      return run.id;
    } catch (error) {
      busy.delete(key);
      throw error;
    }
  }

  return {
    create,
    get: (id) => runs.get(id),
    cancel(run) {
      if (run.finished) return;
      run.cancelled = true;
      stop(run.child);
    },
    remove(run) {
      this.cancel(run);
      runs.delete(run.id);
    },
  };
}
