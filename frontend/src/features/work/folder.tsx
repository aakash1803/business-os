import { useEffect, useState } from 'react';
import { Copy } from 'lucide-react';
import { Button } from '@/components/ui/button';
import type { ServiceType } from '@/features/sales/sales-api';
import type { useFolder } from '@/features/work/use-folder';
import { foldersSupported, readFile, type Folder } from '@/features/work/work-folder';

export function FolderBar({ files }: { files: ReturnType<typeof useFolder> }) {
  return (
    <div className="flex flex-wrap items-center gap-3 rounded-lg border px-4 py-3 text-sm">
      {!foldersSupported() ? (
        <span>Saving and previewing files needs Chrome or Edge.</span>
      ) : files.folder ? (
        <>
          <span>
            Files are kept on this computer in <strong>{files.folder.name}</strong>.
          </span>
          <Button type="button" size="sm" variant="outline" onClick={files.choose}>
            Change folder
          </Button>
        </>
      ) : files.blocked ? (
        <>
          <span>The browser needs your permission to open the folder again.</span>
          <Button type="button" size="sm" onClick={() => files.allow(files.blocked!)}>
            Allow {files.blocked.name}
          </Button>
        </>
      ) : (
        <>
          <span>Choose the folder on this computer where client files are kept.</span>
          <Button type="button" size="sm" onClick={files.choose}>
            Choose folder
          </Button>
        </>
      )}
    </div>
  );
}

export function CopyButton({ text, label }: { text: string; label: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <Button
      type="button"
      size="sm"
      variant="outline"
      onClick={() => void navigator.clipboard.writeText(text).then(() => setCopied(true))}
    >
      <Copy className="h-4 w-4" aria-hidden="true" />
      {copied ? 'Copied' : label}
    </Button>
  );
}

/** Shows the file if it is in the folder on this computer. */
export function SavedFile({
  type,
  version,
  folder,
}: {
  type: ServiceType;
  version: { number?: number; fileName: string | null; fileSize: number | null };
  folder: Folder | null;
}) {
  const path = version.fileName!;
  // Undefined while looking, null when it is not there.
  const [url, setUrl] = useState<string | null>();
  const [size, setSize] = useState<number>();

  useEffect(() => {
    if (!folder) {
      return;
    }
    let made: string | null = null;
    let gone = false;
    void readFile(folder, path).then((file) => {
      if (!gone) {
        made = file && URL.createObjectURL(file);
        setSize(file?.size);
        setUrl(made);
      }
    });
    return () => {
      gone = true;
      if (made) {
        URL.revokeObjectURL(made);
      }
    };
  }, [folder, path]);

  return (
    <div className="space-y-2">
      <p className="break-all text-xs text-muted-foreground">
        {path}
        {version.fileSize != null && ` · ${(version.fileSize / 1024 / 1024).toFixed(1)} MB`}
      </p>
      {folder && url === null && <p className="text-xs text-amber-700">Not found on this PC</p>}
      {folder && url && version.fileSize != null && size !== version.fileSize && (
        <p className="text-xs text-amber-700">The size differs from the file first reported.</p>
      )}
      {folder && url && type === 'IMAGE' && (
        <img src={url} alt={path.split('/').pop()} className="max-h-64 rounded-md border" />
      )}
      {folder && url && type === 'VIDEO' && (
        <video src={url} controls className="max-h-64 rounded-md border" />
      )}
      {folder && url && type !== 'IMAGE' && type !== 'VIDEO' && (
        <a href={url} download={path.split('/').pop()} className="text-primary underline">
          Open the file
        </a>
      )}
    </div>
  );
}
