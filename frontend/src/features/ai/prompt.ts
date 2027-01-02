import type { SavedMessage } from '@/features/ai/ai-api';
import type { Block } from '@/features/ai/step-state';

/** What the model is sent: the imported blocks, then the person's own words. */
export function composePrompt(text: string, blocks: Block[]): string {
  const parts = blocks.filter((block) => block.text).map((block) => `${block.label}:\n${block.text}`);
  if (text) parts.push(text);
  return parts.join('\n\n') || 'See the attached images.';
}

/**
 * The conversation so far about the given services, for a model that has no session of it. Each
 * message is marked with its service, and the latest part is kept.
 */
export function transcript(
  saved: SavedMessage[],
  steps: { id: string; title: string }[],
): string {
  const titles = new Map(steps.map((step) => [step.id, step.title]));
  return saved
    .filter((message) => titles.has(message.stepId))
    .map((message) => {
      const said =
        message.role === 'SENT'
          ? `User: ${composePrompt(message.content, message.blocks.map((b) => ({ ...b, text: b.text ?? undefined, image: undefined })))}`
          : `Assistant: ${message.content}`;
      return `[${titles.get(message.stepId)}] ${said}`;
    })
    .join('\n\n')
    .slice(-20_000);
}

/** Reads the attached pictures. Anything that is not a JPG or PNG is left out. */
export async function readImages(blocks: Block[]) {
  const images: { mediaType: string; data: string }[] = [];
  for (const block of blocks) {
    if (!block.image) continue;
    const response = await fetch(block.image, { credentials: 'include' });
    if (!response.ok) throw new Error(`Unable to read ${block.label}`);
    const blob = await response.blob();
    if (blob.type !== 'image/jpeg' && blob.type !== 'image/png') continue;
    const url = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result as string);
      reader.onerror = () => reject(new Error(`Unable to read ${block.label}`));
      reader.readAsDataURL(blob);
    });
    images.push({ mediaType: blob.type, data: url.slice(url.indexOf(',') + 1) });
  }
  return images;
}
