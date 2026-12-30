import type { ReactNode } from 'react';

/** The coloured banner that opens a main page. */
export function PageHero({
  eyebrow,
  title,
  subtitle,
  action,
  children,
}: {
  eyebrow?: string;
  title: string;
  subtitle?: string;
  action?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <section className="relative overflow-hidden rounded-2xl bg-linear-to-br from-indigo-600 via-indigo-600 to-violet-600 p-5 text-white shadow-lg shadow-indigo-600/20 md:px-7">
      <div
        aria-hidden="true"
        className="absolute -right-10 -top-16 h-52 w-52 rounded-full bg-white/10"
      />
      <div
        aria-hidden="true"
        className="absolute -bottom-20 right-24 h-40 w-40 rounded-full bg-white/10"
      />
      <div className="relative flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div className="space-y-1">
          {eyebrow && <p className="text-sm text-indigo-100">{eyebrow}</p>}
          <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">{title}</h1>
          {subtitle && <p className="text-sm text-indigo-100">{subtitle}</p>}
          {children}
        </div>
        {action}
      </div>
    </section>
  );
}
