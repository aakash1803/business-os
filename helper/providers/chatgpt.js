import { output } from '../tool.js';

// Written from OpenAI's non-interactive mode documentation and NOT yet tried against the real
// tool. Images are left out until the way to attach them has been confirmed.
export const chatgpt = {
  id: 'chatgpt',
  command: 'codex',
  viaShell: true,

  async check() {
    const version = await output('codex', ['--version'], true);
    return version.ok
      ? { ready: true }
      : { ready: false, reason: 'Codex is not installed on this computer' };
  },

  build({ prompt, images, sessionId }) {
    if (images.length > 0) throw new Error('Images are not supported for ChatGPT yet');
    return {
      sessionId,
      args: [
        'exec',
        '--json',
        '--skip-git-repo-check',
        '--sandbox', 'read-only',
        ...(sessionId ? ['resume', sessionId] : []),
        '-',
      ],
      input: prompt,
    };
  },

  parse(line) {
    const event = JSON.parse(line);
    if (event.type === 'thread.started') return { type: 'session', sessionId: event.thread_id };
    if (event.type === 'item.completed' && event.item?.type === 'agent_message') {
      return { type: 'result', text: event.item.text };
    }
    if (event.type === 'error' || event.type === 'turn.failed') {
      return {
        type: 'error',
        message: event.message ?? event.error?.message ?? 'ChatGPT could not answer',
      };
    }
    return null;
  },
};
