import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { createApp } from '../app.js';
import { grok } from '../providers/grok.js';

const APP = 'http://app.test';
const WORK = '11111111-1111-1111-1111-111111111111';

// Stands in for a real tool: Node itself, echoing what it is given.
const echo = {
  id: 'echo',
  command: process.execPath,
  viaShell: false,
  check: async () => ({ ready: true }),
  build: ({ prompt, sessionId }) => ({
    sessionId: sessionId ?? 'new-session-1',
    args: ['-e', "process.stdin.on('data', d => console.log(JSON.stringify(String(d))))"],
    input: `${sessionId ? 'resumed' : 'new'}|${prompt}`,
  }),
  parse: (line) => ({ type: 'result', text: JSON.parse(line) }),
};

let server;
let home;
let url;

before(async () => {
  home = await mkdtemp(join(tmpdir(), 'helper-'));
  server = createApp({ home, key: 'secret', origins: [APP], providers: [echo] });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  url = `http://127.0.0.1:${server.address().port}`;
});

after(async () => {
  server.close();
  await rm(home, { recursive: true, force: true, maxRetries: 5 });
});

const call = (path, { origin = APP, key = 'secret', method = 'GET', body } = {}) =>
  fetch(url + path, {
    method,
    headers: { origin, authorization: `Bearer ${key}` },
    body: body && JSON.stringify(body),
  });

async function run(body) {
  const started = await call('/runs', {
    method: 'POST',
    body: { provider: 'echo', sessionKey: WORK, prompt: 'hello', ...body },
  });
  const { runId } = await started.json();
  const events = await (await call(`/runs/${runId}/events`)).text();
  return JSON.parse(events.trim().split('\n').at(-1));
}

test('refuses other web pages and a wrong key', async () => {
  assert.equal((await call('/health', { origin: 'http://evil.test' })).status, 403);
  assert.equal((await call('/providers', { key: 'guess' })).status, 401);
  assert.deepEqual(await (await call('/health')).json(), { version: '0.1.0', protocol: 1 });
});

test('refuses anything but an id on the command line', async () => {
  const response = await call('/runs', {
    method: 'POST',
    body: { provider: 'echo', sessionKey: WORK, sessionId: '--help & whoami', prompt: 'x' },
  });
  assert.equal(response.status, 400);
});

test('resumes its own session, and sends the history for one it does not have', async () => {
  const first = await run({});
  assert.deepEqual(first, { type: 'done', text: 'new|hello', sessionId: 'new-session-1' });
  assert.equal((await run({ sessionId: first.sessionId })).text, 'resumed|hello');
  const elsewhere = await run({ sessionId: 'from-another-pc', history: 'You: hi' });
  assert.match(elsewhere.text, /^new\|[\s\S]*You: hi[\s\S]*hello$/);
});

test('asks Grok for text only, and puts its pieces together', () => {
  const built = grok.build({ prompt: 'hi', images: [], sessionId: null });
  assert.deepEqual(built.files, { 'prompt.txt': 'hi' });
  assert.equal(built.args[built.args.indexOf('--deny') + 1], '*');
  assert.equal(built.args[built.args.indexOf('--session-id') + 1], built.sessionId);
  built.parse('{"type":"thought","data":"hmm"}');
  built.parse('{"type":"text","data":"Hel"}');
  built.parse('{"type":"text","data":"lo"}');
  assert.deepEqual(built.parse('{"type":"end","stopReason":"end_turn","sessionId":"abc"}'), {
    type: 'result',
    text: 'Hello',
    sessionId: 'abc',
  });
  assert.ok(grok.build({ prompt: 'x', images: [], sessionId: 'abc' }).args.includes('--resume'));
});
