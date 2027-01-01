import { randomBytes } from 'node:crypto';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { createApp, VERSION } from './app.js';
import { chatgpt } from './providers/chatgpt.js';
import { claude } from './providers/claude.js';
import { grok } from './providers/grok.js';

const home = process.env.HELPER_HOME ?? join(homedir(), '.business-os-helper');
const port = Number(process.env.HELPER_PORT ?? 9123);
const origins = (process.env.HELPER_APP_ORIGIN ?? 'http://localhost:9121').split(',');

await mkdir(home, { recursive: true });
const keyFile = join(home, 'pairing-key');
let key = (await readFile(keyFile, 'utf8').catch(() => '')).trim();
if (!key) {
  key = randomBytes(18).toString('base64url');
  await writeFile(keyFile, key, { mode: 0o600 });
}

createApp({ home, key, origins, providers: [chatgpt, claude, grok] }).listen(port, '127.0.0.1', () => {
  console.log(`Business OS helper ${VERSION} on http://127.0.0.1:${port}`);
  console.log(`Accepting requests from: ${origins.join(', ')}`);
  console.log(`Pairing key (paste it into the app once): ${key}`);
});
