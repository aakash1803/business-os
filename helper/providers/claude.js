import { randomUUID } from 'node:crypto';
import { output } from '../tool.js';

export const claude = {
  id: 'claude',
  command: 'claude',
  viaShell: false,

  async check() {
    const status = await output('claude', ['auth', 'status']);
    if (!status.stdout) return { ready: false, reason: 'Claude Code is not installed' };
    return status.stdout.includes('"loggedIn": true') || status.stdout.includes('"loggedIn":true')
      ? { ready: true }
      : { ready: false, reason: 'Sign in to Claude Code on this computer' };
  },

  build({ prompt, images, sessionId }) {
    const id = sessionId ?? randomUUID();
    return {
      sessionId: id,
      args: [
        '-p',
        '--input-format', 'stream-json',
        '--output-format', 'stream-json',
        '--verbose',
        '--include-partial-messages',
        // No tools and none of this computer's own hooks, plugins or instructions: client text is
        // untrusted, and the answer should depend only on what was sent.
        '--tools', '',
        '--strict-mcp-config',
        '--safe-mode',
        ...(sessionId ? ['--resume', id] : ['--session-id', id]),
      ],
      input:
        JSON.stringify({
          type: 'user',
          message: {
            role: 'user',
            content: [
              { type: 'text', text: prompt },
              ...images.map((image) => ({
                type: 'image',
                source: { type: 'base64', media_type: image.mediaType, data: image.data },
              })),
            ],
          },
        }) + '\n',
    };
  },

  /** What one line of output means, if anything. */
  parse(line) {
    const event = JSON.parse(line);
    if (event.type === 'stream_event' && event.event?.delta?.type === 'text_delta') {
      return { type: 'delta', text: event.event.delta.text };
    }
    if (event.type === 'result') {
      return event.is_error
        ? { type: 'error', message: event.result || 'Claude could not answer' }
        : { type: 'result', text: event.result };
    }
    return null;
  },
};
