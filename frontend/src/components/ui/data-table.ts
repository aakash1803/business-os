/** A table whose heading is a soft bar and whose rows light up under the pointer. */
export const TABLE = {
  wrap: 'overflow-x-auto rounded-xl border',
  table: 'w-full text-left text-sm',
  head: 'bg-muted/60 text-xs font-medium text-muted-foreground',
  th: 'px-4 py-3 font-medium',
  row: 'border-t transition-colors hover:bg-secondary/40',
  td: 'px-4 py-3 align-middle',
};

export const initials = (name: string) =>
  name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((word) => word[0].toUpperCase())
    .join('');

/** 2026-12-05 as "5 Dec". */
export const shortDay = (date: string) =>
  new Date(`${date.slice(0, 10)}T00:00:00`).toLocaleDateString('en-IN', {
    day: 'numeric',
    month: 'short',
  });
