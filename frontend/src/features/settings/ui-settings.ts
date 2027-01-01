import { useSyncExternalStore } from 'react';

/** Menu groups that can be hidden. Settings is left out so it can always be reached. */
export const HIDEABLE_SECTIONS = [
  { group: 'Overview', label: 'Overview' },
  { group: 'Daily work', label: 'Daily work' },
  { group: 'Money', label: 'Money' },
  { group: 'Team', label: 'Team' },
];

// Kept in this browser only; nothing is saved on the server.
const key = (tenantId: string) => `ui.hiddenSections.${tenantId}`;
const listeners = new Set<() => void>();

function subscribe(listener: () => void) {
  listeners.add(listener);
  window.addEventListener('storage', listener); // another tab changed it
  return () => {
    listeners.delete(listener);
    window.removeEventListener('storage', listener);
  };
}

export function useHiddenSections(tenantId: string | undefined) {
  // A string, so that React sees the same value until something changes.
  const stored = useSyncExternalStore(
    subscribe,
    () => (tenantId ? (localStorage.getItem(key(tenantId)) ?? '') : ''),
    () => '', // rendering without a browser, as the tests do
  );
  const hidden = stored.split(',').filter(Boolean);

  function setShown(group: string, shown: boolean) {
    if (!tenantId) return;
    const next = hidden.filter((item) => item !== group);
    if (!shown) next.push(group);
    localStorage.setItem(key(tenantId), next.join(','));
    listeners.forEach((listener) => listener());
  }

  return [hidden, setShown] as const;
}
