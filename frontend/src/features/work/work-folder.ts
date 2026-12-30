/**
 * The folder on this computer where the files made for clients are kept. Only Chrome and Edge let
 * a page use one, and they may ask for permission again on a later visit. Nothing is uploaded.
 */

type Permission = 'granted' | 'denied' | 'prompt';

export type Folder = FileSystemDirectoryHandle & {
  queryPermission(options: { mode: 'readwrite' }): Promise<Permission>;
  requestPermission(options: { mode: 'readwrite' }): Promise<Permission>;
};

type PickerWindow = Window & {
  showDirectoryPicker?: (options: { mode: 'readwrite'; id: string }) => Promise<Folder>;
};

const STORE = 'folders';
const KEY = 'client-work';

export const foldersSupported = () =>
  typeof window !== 'undefined' && Boolean((window as PickerWindow).showDirectoryPicker);

function request<T>(
  mode: IDBTransactionMode,
  run: (store: IDBObjectStore) => IDBRequest<T>,
): Promise<T> {
  return new Promise((resolve, reject) => {
    const open = indexedDB.open('business-os', 1);
    open.onupgradeneeded = () => open.result.createObjectStore(STORE);
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const database = open.result;
      const action = run(database.transaction(STORE, mode).objectStore(STORE));
      action.onsuccess = () => {
        resolve(action.result);
        database.close();
      };
      action.onerror = () => {
        reject(action.error);
        database.close();
      };
    };
  });
}

/** The folder chosen earlier, and whether it may be used without asking again. */
export async function savedFolder(): Promise<{ folder: Folder; allowed: boolean } | null> {
  if (!foldersSupported()) {
    return null;
  }
  const folder = await request<Folder | undefined>('readonly', (store) => store.get(KEY));
  if (!folder) {
    return null;
  }
  return { folder, allowed: (await folder.queryPermission({ mode: 'readwrite' })) === 'granted' };
}

/** Must be called from a click. */
export async function chooseFolder(): Promise<void> {
  const folder = await (window as PickerWindow).showDirectoryPicker!({
    mode: 'readwrite',
    id: KEY,
  });
  await request('readwrite', (store) => store.put(folder, KEY));
}

/** Must be called from a click. */
export async function allowFolder(folder: Folder): Promise<void> {
  await folder.requestPermission({ mode: 'readwrite' });
}

const safe = (name: string) =>
  name
    .replace(/[\\/:*?"<>|]+/g, ' ')
    .trim()
    .replace(/\.+$/, '') || 'file';

/** client (last 4 digits) / service / date / type-v1.ext */
export function filePath(
  client: { name: string; phone: string },
  service: string,
  date: string,
  type: string,
  version: number,
  originalName: string,
): string {
  const extension = originalName.includes('.') ? originalName.split('.').pop()!.toLowerCase() : '';
  return [
    safe(`${client.name} (${client.phone.slice(-4)})`),
    safe(service),
    date,
    `${type.toLowerCase()}-v${version}${extension && `.${safe(extension)}`}`,
  ].join('/');
}

export async function saveFile(folder: Folder, path: string, file: File): Promise<void> {
  const parts = path.split('/');
  const name = parts.pop()!;
  let directory: FileSystemDirectoryHandle = folder;
  for (const part of parts) {
    directory = await directory.getDirectoryHandle(part, { create: true });
  }
  const writable = await (await directory.getFileHandle(name, { create: true })).createWritable();
  await writable.write(file);
  await writable.close();
}

/** Null when the file is not in the folder on this computer. */
export async function readFile(folder: Folder, path: string): Promise<File | null> {
  const parts = path.split('/');
  const name = parts.pop()!;
  try {
    let directory: FileSystemDirectoryHandle = folder;
    for (const part of parts) {
      directory = await directory.getDirectoryHandle(part);
    }
    return await (await directory.getFileHandle(name)).getFile();
  } catch {
    return null;
  }
}
