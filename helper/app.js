import { timingSafeEqual } from 'node:crypto';
import { createServer } from 'node:http';
import { createRuns } from './runs.js';

export const VERSION = '0.1.0';
/** Goes up only when an endpoint or event changes in a way an older app or helper cannot handle. */
export const PROTOCOL = 1;

const MAX_BODY = 40 * 1024 * 1024;
const SESSION_KEY = /^[0-9a-f-]{36}$/;
const IMAGE_TYPES = new Set(['image/jpeg', 'image/png']);

const fail = (status, message) => Object.assign(new Error(message), { status });

async function readJson(request) {
  const parts = [];
  let size = 0;
  for await (const part of request) {
    size += part.length;
    if (size > MAX_BODY) throw fail(413, 'The request is too large');
    parts.push(part);
  }
  try {
    return JSON.parse(Buffer.concat(parts).toString('utf8'));
  } catch {
    throw fail(400, 'Not valid JSON');
  }
}

function checkRun(body) {
  const { sessionKey, sessionId = null, prompt, history = '', images = [] } = body;
  if (!SESSION_KEY.test(sessionKey ?? '')) throw fail(400, 'Bad session key');
  // The id ends up on a command line, so nothing but an id is accepted.
  if (sessionId !== null && !/^[0-9a-zA-Z-]{8,64}$/.test(sessionId)) throw fail(400, 'Bad session id');
  if (typeof prompt !== 'string' || !prompt.trim() || typeof history !== 'string') {
    throw fail(400, 'Nothing to send');
  }
  if (!Array.isArray(images) || images.length > 10
      || images.some((i) => !IMAGE_TYPES.has(i?.mediaType) || typeof i.data !== 'string')) {
    throw fail(400, 'Only up to 10 JPG or PNG images');
  }
  return { sessionKey, sessionId, prompt, history, images };
}

export function createApp({ home, key, origins, providers }) {
  const runs = createRuns(home);
  const expected = Buffer.from(`Bearer ${key}`);
  const paired = (header = '') => {
    const given = Buffer.from(header);
    return given.length === expected.length && timingSafeEqual(given, expected);
  };

  async function route(request, response) {
    const { method } = request;
    const path = new URL(request.url, 'http://localhost').pathname;
    const send = (status, body) => {
      response.writeHead(status, body ? { 'content-type': 'application/json' } : {});
      response.end(body ? JSON.stringify(body) : undefined);
    };

    // Only this computer, and only the app: other web pages must not reach the tools.
    if (!/^(127\.0\.0\.1|localhost)(:\d+)?$/.test(request.headers.host ?? '')) return send(403);
    const origin = request.headers.origin;
    if (!origins.includes(origin)) return send(403);
    response.setHeader('access-control-allow-origin', origin);
    response.setHeader('access-control-allow-headers', 'authorization, content-type');
    response.setHeader('access-control-allow-methods', 'GET, POST, DELETE');
    response.setHeader('access-control-allow-private-network', 'true');
    response.setHeader('vary', 'origin');
    if (method === 'OPTIONS') return send(204);

    if (method === 'GET' && path === '/health') return send(200, { version: VERSION, protocol: PROTOCOL });
    if (!paired(request.headers.authorization)) return send(401, { message: 'Wrong pairing key' });

    if (method === 'GET' && path === '/providers') {
      return send(200, await Promise.all(providers.map(async (p) => ({ id: p.id, ...(await p.check()) }))));
    }
    if (method === 'POST' && path === '/runs') {
      const body = await readJson(request);
      const provider = providers.find((p) => p.id === body.provider);
      if (!provider?.build) throw fail(400, 'This model is not supported yet');
      return send(200, { runId: await runs.create(provider, checkRun(body)) });
    }

    const [, id, action] = path.match(/^\/runs\/([0-9a-f-]{36})(?:\/(events|cancel))?$/) ?? [];
    const run = id && runs.get(id);
    if (!run) return send(404, { message: 'Not found' });
    if (method === 'DELETE' && !action) {
      runs.remove(run);
      return send(204);
    }
    if (method === 'POST' && action === 'cancel') {
      runs.cancel(run);
      return send(204);
    }
    if (method === 'GET' && action === 'events') {
      // One JSON object to a line: what has happened so far, then the rest as it happens.
      response.writeHead(200, { 'content-type': 'application/x-ndjson', 'cache-control': 'no-store' });
      const write = (event) => {
        response.write(`${JSON.stringify(event)}\n`);
        if (event.type === 'done' || event.type === 'error') response.end();
      };
      run.events.forEach(write);
      if (!run.finished) {
        run.listeners.add(write);
        response.on('close', () => run.listeners.delete(write));
      }
      return;
    }
    return send(404, { message: 'Not found' });
  }

  return createServer((request, response) => {
    route(request, response).catch((error) => {
      if (response.headersSent) return response.end();
      response.writeHead(error.status ?? 500, { 'content-type': 'application/json' });
      response.end(JSON.stringify({ message: error.message }));
    });
  });
}
