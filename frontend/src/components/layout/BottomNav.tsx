import { CalendarCheck, LayoutDashboard, ListChecks, Menu } from 'lucide-react';
import { NavLink } from 'react-router-dom';
import { cn } from '@/lib/utils';

const ITEM = 'flex min-h-16 flex-1 flex-col items-center justify-center gap-1 text-xs font-medium';

/** An employee's everyday screens, at the bottom of a phone where a thumb reaches. */
export function BottomNav({ tenantId, onMore }: { tenantId: string; onMore: () => void }) {
  const items = [
    { label: 'Home', to: `/workspaces/${tenantId}`, icon: LayoutDashboard, end: true },
    { label: 'Calls', to: `/workspaces/${tenantId}/today`, icon: ListChecks, end: false },
    {
      label: 'Attendance',
      to: `/workspaces/${tenantId}/my-attendance`,
      icon: CalendarCheck,
      end: false,
    },
  ];

  return (
    <nav
      aria-label="Quick navigation"
      className="fixed inset-x-0 bottom-0 z-40 flex border-t bg-card pb-[env(safe-area-inset-bottom)] lg:hidden"
    >
      {items.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          end={item.end}
          className={({ isActive }) =>
            cn(ITEM, isActive ? 'text-primary' : 'text-muted-foreground')
          }
        >
          <item.icon className="h-5 w-5" aria-hidden="true" />
          {item.label}
        </NavLink>
      ))}
      <button type="button" onClick={onMore} className={cn(ITEM, 'text-muted-foreground')}>
        <Menu className="h-5 w-5" aria-hidden="true" />
        More
      </button>
    </nav>
  );
}
