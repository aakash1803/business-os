import type { ReactNode } from 'react';
import { PageHero } from '@/components/layout/PageHero';

function greeting(hour: number): string {
  if (hour < 12) return 'Good morning';
  return hour < 17 ? 'Good afternoon' : 'Good evening';
}

/** The dashboard's banner: a greeting, the business and the date. */
export function DashboardHero({
  businessName,
  personName,
  tags,
  action,
}: {
  businessName: string;
  personName: string | null | undefined;
  tags: string[];
  action?: ReactNode;
}) {
  const now = new Date();
  const firstName = personName?.trim().split(/\s+/)[0];

  return (
    <PageHero
      eyebrow={`${greeting(now.getHours())}${firstName ? `, ${firstName}` : ''}`}
      title={businessName}
      subtitle={now.toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long' })}
      action={action}
    >
      <p className="flex flex-wrap gap-2 pt-2">
        {tags.map((tag) => (
          <span key={tag} className="rounded-full bg-white/15 px-2.5 py-0.5 text-xs font-medium">
            {tag}
          </span>
        ))}
      </p>
    </PageHero>
  );
}
