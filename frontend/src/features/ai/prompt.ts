import type { SavedMessage } from '@/features/ai/ai-api';
import type { Block } from '@/features/ai/step-state';

/** What the model is sent: the imported blocks, then the person's own words. */
export function composePrompt(text: string, blocks: Block[]): string {
  const parts = blocks.filter((block) => block.text).map((block) => `${block.label}:\n${block.text}`);
  if (text) parts.push(text);
  return parts.join('\n\n') || 'See the attached images.';
}

/** The conversation so far, for a model that has no session of it. The latest part is kept. */
export function transcript(saved: SavedMessage[]): string {
  return saved
    .map((message) =>
      message.role === 'SENT'
        ? `User: ${composePrompt(message.content, message.blocks.map((b) => ({ ...b, text: b.text ?? undefined, image: undefined })))}`
        : `Assistant: ${message.content}`,
    )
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
