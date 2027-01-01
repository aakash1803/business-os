import { useEffect, useState, type ClipboardEvent } from 'react';
import { X } from 'lucide-react';

/** The same limits the server applies. */
const usable = (file: File) =>
  ['image/jpeg', 'image/png'].includes(file.type) && file.size <= 5 * 1024 * 1024;

export const IMAGE_HINT = 'JPG or PNG, up to 5 MB each. You can also paste a copied image.';

/** Images on the clipboard, so that one copied from a chat can be pasted straight in. */
export function pastedImages(event: ClipboardEvent): File[] {
  const files = Array.from(event.clipboardData.files).filter(usable);
  if (files.length > 0) {
    event.preventDefault();
  }
  return files;
}

export function ImagePicker({
  disabled,
  onPick,
}: {
  disabled?: boolean;
  onPick: (files: File[]) => void;
}) {
  const [skipped, setSkipped] = useState(false);
  return (
    <div className="space-y-1">
      <input
        type="file"
        multiple
        accept="image/jpeg,image/png"
        aria-label="Add images"
        disabled={disabled}
        onChange={(event) => {
          const files = Array.from(event.target.files ?? []);
          setSkipped(!files.every(usable));
          onPick(files.filter(usable));
          event.target.value = '';
        }}
        className="block w-full text-sm text-muted-foreground file:mr-3 file:h-9 file:cursor-pointer file:rounded-md file:border-0 file:bg-primary file:px-4 file:text-sm file:font-medium file:text-primary-foreground file:shadow-sm hover:file:bg-primary/90 disabled:opacity-50"
      />
      <p className="text-xs text-muted-foreground">{IMAGE_HINT}</p>
      {skipped && (
        <p role="alert" className="text-xs text-destructive">
          Some files were left out.
        </p>
      )}
    </div>
  );
}

export function Thumbnail({
  src,
  label,
  onRemove,
}: {
  src: string;
  label: string;
  onRemove: () => void;
}) {
  return (
    <li className="relative">
      <a href={src} target="_blank" rel="noreferrer" title="Open full size">
        <img src={src} alt={label} className="h-28 w-28 rounded-lg border object-cover" />
      </a>
      <button
        type="button"
        aria-label={`Remove ${label}`}
        onClick={onRemove}
        className="absolute -right-2 -top-2 rounded-full border bg-background p-1 shadow"
      >
        <X className="h-3 w-3" aria-hidden="true" />
      </button>
    </li>
  );
}

/** A picture chosen but not yet uploaded. */
export function PendingThumbnail({ file, onRemove }: { file: File; onRemove: () => void }) {
  const [url, setUrl] = useState('');
  useEffect(() => {
    const made = URL.createObjectURL(file);
    setUrl(made);
    return () => URL.revokeObjectURL(made);
  }, [file]);
  return url ? <Thumbnail src={url} label={file.name} onRemove={onRemove} /> : null;
}
