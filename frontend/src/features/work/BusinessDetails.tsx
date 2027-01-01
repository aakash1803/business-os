import { useState } from 'react';
import { Button } from '@/components/ui/button';
import {
  addWorkImage,
  removeWorkImage,
  saveWorkDetails,
  workImageUrl,
  type WorkDetail,
} from '@/features/work/board-api';
import { ImagePicker, pastedImages, Thumbnail } from '@/features/work/ClientImages';

/** What the business owner sent: their details and pictures, both editable. */
export function BusinessDetails({
  tenantId,
  workId,
  work,
  busy,
  run,
}: {
  tenantId: string;
  workId: string;
  work: WorkDetail;
  busy: boolean;
  run: (action: () => Promise<void>, options?: { onSuccess: () => void }) => void;
}) {
  // Null until something is typed, so that the saved text shows.
  const [draft, setDraft] = useState<string | null>(null);
  const saved = work.businessDetails ?? '';
  const text = draft ?? saved;

  const upload = (files: File[]) => {
    if (files.length > 0) {
      run(async () => {
        for (const file of files) {
          await addWorkImage(tenantId, workId, file);
        }
      });
    }
  };

  return (
    <div className="space-y-3" onPaste={(event) => upload(pastedImages(event))}>
      <label className="block space-y-1.5 text-sm font-medium">
        Business details
        <textarea
          rows={6}
          maxLength={4000}
          value={text}
          onChange={(event) => setDraft(event.target.value)}
          className="w-full rounded-md border border-input bg-background p-3 text-sm font-normal"
        />
      </label>
      <Button
        type="button"
        size="sm"
        disabled={busy || text.trim() === '' || text.trim() === saved}
        onClick={() =>
          run(() => saveWorkDetails(tenantId, workId, text), { onSuccess: () => setDraft(null) })
        }
      >
        Save details
      </Button>

      <p className="text-sm font-medium">Images from the business owner</p>
      {work.images.length > 0 && (
        <ul className="flex flex-wrap gap-3">
          {work.images.map((name, index) => (
            <Thumbnail
              key={name}
              src={workImageUrl(tenantId, workId, name)}
              label={`Image ${index + 1}`}
              onRemove={() => {
                if (window.confirm('Remove this image?')) {
                  run(() => removeWorkImage(tenantId, workId, name));
                }
              }}
            />
          ))}
        </ul>
      )}
      <ImagePicker disabled={busy} onPick={upload} />
    </div>
  );
}
