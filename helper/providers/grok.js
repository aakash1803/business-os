import { randomUUID } from 'node:crypto';
import { access } from 'node:fs/promises';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { output } from '../tool.js';

// Written from xAI's headless mode documentation (xai-org/grok-build, user guide) and NOT yet
// tried against the real tool. Images are left out: the documentation gives no way to attach them.

// Grok reads the hooks, MCP servers and instructions of Claude Code and Cursor unless told not to.
const OFF = Object.fromEntries(
  ['CLAUDE', 'CURSOR'].flatMap((tool) =>
    ['RULES', 'HOOKS', 'MCPS', 'SKILLS', 'AGENTS'].map((kind) => [`GROK_${tool}_${kind}_ENABLED`, 'false']),
  ),
);

export const grok = {
  id: 'grok',
  command: 'grok',
  viaShell: false,

  async check() {
    const version = await output('grok', ['--version']);
    if (!version.ok) return { ready: false, reason: 'Grok is not installed on this computer' };
    // There is no command that reports the sign-in, so look for what signing in leaves behind.
    const saved = join(process.env.GROK_HOME ?? join(homedir(), '.grok'), 'auth.json');
    const signedIn = Boolean(process.env.XAI_API_KEY) || (await access(saved).then(() => true, () => false));
    return signedIn ? { ready: true } : { ready: false, reason: 'Sign in to Grok on this computer (grok login)' };
  },

  build({ prompt, images, sessionId }) {
    if (images.length > 0) throw new Error('Images are not supported for Grok yet');
    const id = sessionId ?? randomUUID();
    let text = '';
    return {
      sessionId: id,
      args: [
        // Grok does not read standard input, so the prompt goes in a file in the work's folder.
        '--prompt-file', 'prompt.txt',
        '--output-format', 'streaming-json',
        // Client text is untrusted: no tools, no web, no helpers of its own.
        '--deny', '*',
        '--permission-mode', 'dontAsk',
        '--disable-web-search',
        '--no-subagents',
        '--no-plan',
        '--no-auto-update',
        ...(sessionId ? ['--resume', id] : ['--session-id', id]),
      ],
      files: { 'prompt.txt': prompt },
      env: { ...OFF, GROK_MEMORY: '0' },
      // The answer comes only in pieces, so they are put together here.
      parse(line) {
        const event = JSON.parse(line);
        if (event.type === 'text') {
          text += event.data;
          return { type: 'delta', text: event.data };
        }
        if (event.type === 'end') {
          return text
            ? { type: 'result', text, sessionId: event.sessionId }
            : { type: 'error', message: `Grok did not answer (${event.stopReason})` };
        }
        if (event.type === 'error') return { type: 'error', message: event.message || 'Grok could not answer' };
        return null;
      },
    };
  },
};
