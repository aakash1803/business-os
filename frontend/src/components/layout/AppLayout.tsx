import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { NavLink, Outlet, useLocation, useParams } from 'react-router-dom';
import {
  AlertCircle,
  Building2,
  CalendarCheck,
  ChartColumn,
  CreditCard,
  IndianRupee,
  Landmark,
  Layers,
  LayoutDashboard,
  ListChecks,
  Loader2,
  LogOut,
  Menu,
  Package,
  PhoneCall,
  Gift,
  ShoppingBag,
  SquareKanban,
  TrendingUp,
  Settings,
  Sparkles,
  ClipboardList,
  GraduationCap,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { BottomNav } from '@/components/layout/BottomNav';
import { setupTabs } from '@/components/layout/setup-tabs';
import { Button } from '@/components/ui/button';
import { CheckInBar } from '@/features/attendance/CheckInBar';
import { useAuth } from '@/features/auth/useAuth';
import { Avatar } from '@/features/profile/Avatar';
import { TrainingBanner } from '@/features/training/TrainingBanner';
import { myProfileQueryOptions } from '@/features/profile/profile-query';
import { useHiddenSections } from '@/features/settings/ui-settings';
import { tenantCapabilitiesQueryOptions } from '@/features/catalogue/catalogue-query';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import {
  findWorkspaceByTenantId,
  can,
  formatTenantRole,
  ownsABusiness,
} from '@/features/workspaces/workspace-state';
import { useMediaQuery } from '@/hooks/use-media-query';
import { featureFlags } from '@/lib/features';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

export function AppLayout() {
  const { user, logout } = useAuth();
  const { tenantId } = useParams<{ tenantId?: string }>();
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [logoutError, setLogoutError] = useState<string | null>(null);
  const isDesktop = useMediaQuery('(min-width: 1024px)');

  const workspaces = workspacesQuery.isError ? [] : (workspacesQuery.data ?? []);
  const activeWorkspace = findWorkspaceByTenantId(workspaces, tenantId);
  const capabilitiesQuery = useQuery(
    tenantCapabilitiesQueryOptions(user?.sub, activeWorkspace?.tenantId),
  );
  const catalogueEnabled =
    !capabilitiesQuery.isError &&
    Boolean(
      capabilitiesQuery.data?.some(
        (item) => item.capability === 'CATALOGUE' && item.enabled,
      ),
    );

  const workspacesNavItem = {
    label: 'Workspaces',
    to: '/workspaces',
    icon: Building2,
    end: true,
  };

  // An employee with a single business has nothing to switch between.
  const showWorkspacesNav = ownsABusiness(workspaces) || workspaces.length > 1;

  const { pathname } = useLocation();
  const [hiddenSections] = useHiddenSections(activeWorkspace?.tenantId);
  const setupItems =
    activeWorkspace !== null && !workspacesQuery.isError ? setupTabs(activeWorkspace) : [];
  const onSetup = setupItems.some((tab) => tab.to === pathname);

  const navigationItems = workspacesQuery.isError
    ? [workspacesNavItem]
    : activeWorkspace !== null
      ? [
          {
            label: 'Dashboard',
            to: `/workspaces/${activeWorkspace.tenantId}`,
            icon: LayoutDashboard,
            end: true,
          },
          ...(featureFlags.leads && activeWorkspace.role !== 'OWNER'
            ? [
              {
                label: "Today's Tasks",
                to: `/workspaces/${activeWorkspace.tenantId}/today`,
                icon: ListChecks,
                end: true,
              },
              ]
            : []),
          ...(activeWorkspace.role !== 'OWNER'
            ? [
              {
                label: 'Training',
                to: `/workspaces/${activeWorkspace.tenantId}/training`,
                icon: GraduationCap,
                end: true,
              },
              ]
            : []),
          ...(featureFlags.leads
            ? [
              {
                label: 'Work board',
                to: `/workspaces/${activeWorkspace.tenantId}/work`,
                icon: SquareKanban,
                end: false,
              },
              ]
            : []),
          ...(featureFlags.leads
            ? [
              {
                label: 'Generate with AI',
                to: `/workspaces/${activeWorkspace.tenantId}/ai`,
                icon: Sparkles,
                end: false,
              },
              ]
            : []),
          ...(featureFlags.leads && can(activeWorkspace, 'TASKS_ASSIGN')
            ? [
              {
                label: 'Assign tasks',
                to: `/workspaces/${activeWorkspace.tenantId}/assign`,
                icon: ClipboardList,
                end: false,
              },
              ]
            : []),
          ...(featureFlags.leads && can(activeWorkspace, 'TASKS_ASSIGN')
            ? [
              {
                label: 'Sales',
                to: `/workspaces/${activeWorkspace.tenantId}/sales`,
                icon: ShoppingBag,
                end: true,
              },
              ]
            : []),
          ...(featureFlags.leads
            ? [
              {
                label: 'Incentives',
                to: `/workspaces/${activeWorkspace.tenantId}/incentives`,
                icon: Gift,
                end: true,
              },
              ]
            : []),
          ...(featureFlags.leads && activeWorkspace.role === 'OWNER'
            ? [
              {
                label: 'Profit',
                to: `/workspaces/${activeWorkspace.tenantId}/profit`,
                icon: TrendingUp,
                end: true,
              },
              ]
            : []),
          ...(featureFlags.leads && can(activeWorkspace, 'LEADS_VIEW_ALL')
            ? [
              {
                label: 'Team Progress',
                to: `/workspaces/${activeWorkspace.tenantId}/progress`,
                icon: ChartColumn,
                end: false,
              },
              ]
            : []),
          ...(featureFlags.leads && can(activeWorkspace, 'REVENUE_VIEW')
            ? [
              {
                label: 'Revenue',
                to: `/workspaces/${activeWorkspace.tenantId}/revenue`,
                icon: IndianRupee,
                end: false,
              },
              ]
            : []),
          ...(featureFlags.leads
            ? [
              {
                label: 'Leads',
                to: `/workspaces/${activeWorkspace.tenantId}/leads`,
                icon: PhoneCall,
                end: true,
              },
              ]
            : []),
          ...(activeWorkspace.role === 'OWNER'
            ? [
              {
                label: 'Payment accounts',
                to: `/workspaces/${activeWorkspace.tenantId}/payment-accounts`,
                icon: Landmark,
                end: true,
              },
              ]
            : []),
          {
            label: 'Billing',
            to: `/workspaces/${activeWorkspace.tenantId}/billing`,
            icon: CreditCard,
            end: false,
          },
          {
            label: 'Customers',
            to: `/workspaces/${activeWorkspace.tenantId}/customers`,
            icon: Users,
            end: false,
          },
          ...(catalogueEnabled
            ? [
                {
                  label: 'Catalogue',
                  to: `/workspaces/${activeWorkspace.tenantId}/catalogue`,
                  icon: Package,
                  end: false,
                },
              ]
            : []),
          ...(activeWorkspace.role === 'OWNER'
            ? [
              {
                label: 'Attendance',
                to: `/workspaces/${activeWorkspace.tenantId}/attendance`,
                icon: CalendarCheck,
                end: true,
              },
              ]
            : [
              {
                label: 'My Attendance',
                to: `/workspaces/${activeWorkspace.tenantId}/my-attendance`,
                icon: CalendarCheck,
                end: true,
              },
              ]),
          {
            label: 'Team',
            to: `/workspaces/${activeWorkspace.tenantId}/team`,
            icon: UserCheck,
            end: true,
          },
          ...(setupItems.length > 0
            ? [
              {
                label: 'Setup',
                to: setupItems[0].to,
                icon: Settings,
                end: true,
                // Stays highlighted on every tab of the section.
                active: onSetup,
              },
              ]
            : []),
          ...(showWorkspacesNav ? [workspacesNavItem] : []),
        ]
      : [workspacesNavItem];

  // Grouped by what the page is for; anything not listed here belongs to the business itself.
  const GROUPS: [string, string[]][] = [
    ['Overview', ['Dashboard', 'Leads', 'Assign tasks', 'Sales', 'Customers', 'Catalogue']],
    ['My work', ["Today's Tasks", 'Training', 'My Attendance']],
    ['Daily work', ['Work board', 'Generate with AI']],
    ['Money', ['Revenue', 'Profit', 'Incentives', 'Billing', 'Payment accounts']],
    ['Team', ['Team', 'Team Progress', 'Attendance']],
  ];
  const listed = GROUPS.flatMap(([, labels]) => labels);
  const navigationGroups = [
    ...GROUPS.map(([title, labels]) => ({
      title,
      items: labels.flatMap((label) => navigationItems.filter((item) => item.label === label)),
    })),
    { title: 'Settings', items: navigationItems.filter((item) => !listed.includes(item.label)) },
  ].filter((group) => group.items.length > 0 && !hiddenSections.includes(group.title));

  const navigation = navigationGroups.map((group) => (
    <div key={group.title} className="space-y-0.5">
      <p className="px-3 pb-1 pt-3 text-[11px] font-semibold uppercase tracking-wider text-muted-foreground/70">
        {group.title}
      </p>
      {group.items.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          end={item.end}
          onClick={() => setMobileMenuOpen(false)}
          className={({ isActive }) =>
            cn(
              'flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors',
              isActive || ('active' in item && item.active)
                ? 'bg-primary text-primary-foreground shadow-md shadow-primary/25'
                : 'text-muted-foreground hover:bg-secondary/60 hover:text-foreground',
            )
          }
        >
          <item.icon className="h-4 w-4" />
          {item.label}
        </NavLink>
      ))}
    </div>
  ));

  const showBottomNav =
    featureFlags.leads && activeWorkspace !== null && activeWorkspace.role !== 'OWNER';
  const headerTitle = activeWorkspace !== null ? activeWorkspace.name : 'Workspaces';
  // Profiles belong to a business; outside one, only a person's single business can be meant.
  const profileWorkspace = activeWorkspace ?? (workspaces.length === 1 ? workspaces[0] : null);
  const profileQuery = useQuery(
    myProfileQueryOptions(user?.sub, profileWorkspace?.tenantId),
  );
  const profileName = profileQuery.data?.fullName ?? (user?.name?.trim() || user?.email || '');

  useEffect(() => {
    if (isDesktop) {
      setMobileMenuOpen(false);
    }
  }, [isDesktop]);

  const profileContent = (
    <>
      <Avatar name={profileName} />
      <span className="min-w-0">
        <span className="block truncate text-sm font-semibold">{profileName}</span>
        <span className="block truncate text-xs text-muted-foreground">
          {profileWorkspace ? formatTenantRole(profileWorkspace.role) : user?.email}
        </span>
      </span>
    </>
  );
  const profileSection = (
    <div className="border-t p-3">
      {profileWorkspace ? (
        <NavLink
          to={`/workspaces/${profileWorkspace.tenantId}/profile`}
          onClick={() => setMobileMenuOpen(false)}
          aria-label={`Open your profile, ${profileName}`}
          className={({ isActive }) =>
            cn(
              'flex items-center gap-3 rounded-lg p-2 transition-colors hover:bg-secondary/60',
              isActive && 'bg-secondary',
            )
          }
        >
          {profileContent}
        </NavLink>
      ) : (
        <div className="flex items-center gap-3 p-2">{profileContent}</div>
      )}
    </div>
  );

  async function handleLogout() {
    if (isLoggingOut) {
      return;
    }
    setIsLoggingOut(true);
    setLogoutError(null);
    try {
      await logout();
    } catch (error: unknown) {
      setLogoutError(getErrorMessage(error, 'Failed to log out. Please try again.'));
      setIsLoggingOut(false);
    }
  }

  return (
    <div className="min-h-screen bg-background text-foreground flex flex-col lg:flex-row">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:flex lg:w-64 lg:flex-col lg:fixed lg:inset-y-0 border-r bg-card">
        <div className="flex h-16 items-center gap-2.5 px-6 border-b">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary text-primary-foreground">
            <Layers className="h-4 w-4" />
          </div>
          <span className="text-base font-semibold tracking-tight">Business OS</span>
        </div>
    
        <nav className="flex-1 overflow-y-auto px-3 pb-4" aria-label="Primary navigation">
          {navigation}
        </nav>

        {profileSection}
      </aside>

      {/* Mobile & Tablet Drawer */}
      {mobileMenuOpen && (
        <div className="fixed inset-0 z-50 lg:hidden" role="dialog" aria-modal="true">
          <div
            className="fixed inset-0 bg-foreground/20 backdrop-blur-xs"
            onClick={() => setMobileMenuOpen(false)}
          />
          <div className="fixed inset-y-0 left-0 flex w-72 max-w-[80vw] flex-col border-r bg-card shadow-lg">
            <div className="flex h-16 items-center justify-between px-4 border-b">
              <div className="flex items-center gap-2.5">
                <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary text-primary-foreground">
                  <Layers className="h-4 w-4" />
                </div>
                <span className="text-base font-semibold tracking-tight">Business OS</span>
              </div>
              <Button
                variant="ghost"
                size="icon"
                aria-label="Close navigation menu"
                onClick={() => setMobileMenuOpen(false)}
              >
                <X className="h-4 w-4" />
              </Button>
            </div>

            <nav className="flex-1 overflow-y-auto px-3 pb-4" aria-label="Mobile navigation">
              {navigation}
            </nav>
            {profileSection}
          </div>
        </div>
      )}

      {/* Main Content Shell */}
      <div className="flex flex-1 flex-col lg:pl-64">
        <header className="sticky top-0 z-30 flex h-16 items-center justify-between border-b bg-background/95 px-4 backdrop-blur-xs md:px-6 lg:px-8">
          <div className="flex items-center gap-3">
            <Button
              variant="ghost"
              size="icon"
              className="lg:hidden"
              aria-label="Open navigation menu"
              onClick={() => setMobileMenuOpen(true)}
            >
              <Menu className="h-5 w-5" />
            </Button>
            <div className="flex items-center gap-2 lg:hidden">
              <div className="flex h-7 w-7 items-center justify-center rounded-md bg-primary text-primary-foreground">
                <Layers className="h-3.5 w-3.5" />
              </div>
              <span className="text-sm font-semibold tracking-tight">Business OS</span>
            </div>
            <span className="hidden text-sm font-medium text-muted-foreground lg:inline">
              {headerTitle}
            </span>
          </div>

          <div className="flex items-center gap-3">
            <span className="hidden text-xs font-medium text-muted-foreground sm:inline">
              v0.1.0
            </span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              disabled={isLoggingOut}
              aria-label={isLoggingOut ? 'Logging out' : 'Logout'}
              onClick={() => void handleLogout()}
            >
              {isLoggingOut ? (
                <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              ) : (
                <LogOut className="h-4 w-4" aria-hidden="true" />
              )}
              <span>{isLoggingOut ? 'Logging out...' : 'Logout'}</span>
            </Button>
          </div>
        </header>

        <main
          className={cn(
            'flex-1 px-4 py-6 md:px-6 md:py-8 lg:px-8',
            // Room for the bottom menu.
            showBottomNav && 'pb-24 md:pb-24 lg:pb-8',
          )}
        >
          <div className="mx-auto w-full max-w-7xl space-y-4">
            {logoutError !== null && (
              <div
                role="alert"
                className="flex items-center justify-between gap-3 rounded-lg border border-destructive/30 bg-destructive/5 px-4 py-3 text-sm text-destructive"
              >
                <div className="flex items-center gap-2">
                  <AlertCircle className="h-4 w-4 shrink-0" aria-hidden="true" />
                  <span>{logoutError}</span>
                </div>
                <Button
                  type="button"
                  variant="ghost"
                  size="icon"
                  className="h-7 w-7 text-destructive hover:text-destructive"
                  aria-label="Dismiss logout error"
                  onClick={() => setLogoutError(null)}
                >
                  <X className="h-4 w-4" aria-hidden="true" />
                </Button>
              </div>
            )}
            {activeWorkspace !== null && activeWorkspace.role !== 'OWNER' && (
              <CheckInBar
                key={activeWorkspace.tenantId}
                userSub={user?.sub}
                tenantId={activeWorkspace.tenantId}
              />
            )}
            {activeWorkspace !== null && activeWorkspace.role !== 'OWNER' && (
              <TrainingBanner tenantId={activeWorkspace.tenantId} userSub={user?.sub} />
            )}
            {onSetup && (
              <nav
                aria-label="Setup sections"
                className="mb-6 flex gap-1 overflow-x-auto border-b"
              >
                {setupItems.map((tab) => (
                  <NavLink
                    key={tab.to}
                    to={tab.to}
                    end
                    className={({ isActive }) =>
                      cn(
                        '-mb-px whitespace-nowrap border-b-2 px-4 py-2 text-sm font-medium transition-colors',
                        isActive
                          ? 'border-primary text-foreground'
                          : 'border-transparent text-muted-foreground hover:text-foreground',
                      )
                    }
                  >
                    {tab.label}
                  </NavLink>
                ))}
              </nav>
            )}
            <Outlet />
          </div>
        </main>
      </div>

      {showBottomNav && activeWorkspace !== null && (
        <BottomNav tenantId={activeWorkspace.tenantId} onMore={() => setMobileMenuOpen(true)} />
      )}
    </div>
  );
}
