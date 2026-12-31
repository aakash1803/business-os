import assert from 'node:assert/strict';
import { myTrainingQueryOptions } from '@/features/training/training-query';
import { afterEach, describe, it } from 'node:test';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import {
  buildInvitationAcceptUrl,
  clearPendingInvitationToken,
  extractInvitationTokenFromHash,
  readPendingInvitationToken,
  resolveAndPreserveInvitationToken,
  storePendingInvitationToken,
} from '@/features/team/invitation-token';
import { InvitationAcceptPage } from '@/features/team/InvitationAcceptPage';
import {
  canManageTeam,
  countActiveOwners,
  handleTeamMutationError,
  isLastActiveOwner,
  validateInviteForm,
} from '@/features/team/team-form';
import {
  invalidateAfterInvitationAcceptance,
  invalidateTeamInvitations,
  invalidateTeamMembers,
  teamKeys,
  staffRolesQueryOptions,
  tenantInvitationsQueryOptions,
  tenantMembersQueryOptions,
  teamMemberQueryOptions,
} from '@/features/team/team-query';
import { myAttendanceQueryOptions } from '@/features/attendance/attendance-api';
import { leadListQueryOptions, todayQueryOptions, nextPendingLead, type TodayList } from '@/features/leads/lead-api';
import { phoneCells } from '@/features/leads/lead-file';
import { TeamProgressPage } from '@/features/leads/ProgressPages';
import { RevenueChart } from '@/features/leads/RevenueChart';
import { OwnerSummary } from '@/features/leads/OwnerSummary';
import { teamProgressQueryOptions, type TeamProgress } from '@/features/leads/progress-api';
import { upiLink } from '@/features/paypage/paypage-api';
import { TodayPage } from '@/features/leads/TodayPage';
import { LeadsPage } from '@/features/leads/LeadsPage';
import { TeamMemberPage } from '@/features/team/TeamMemberPage';
import { TeamPage } from '@/features/team/TeamPage';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { WorkspaceEntryPage } from '@/features/workspaces/WorkspaceEntryPage';
import {
  acceptInvitation,
  createTenantInvitation,
  inspectInvitation,
  listTenantInvitations,
  listTenantMembers,
  revokeTenantInvitation,
  updateTenantMemberRole,
  updateTenantMemberStatus,
} from '@/services/team-service';
import type {
  InvitationInspection,
  TenantInvitation,
  TenantMember,
} from '@/types/team';
import { env, resolveFrontendBaseUrl } from '@/lib/env';
import type { TenantContext, TenantRole, WorkspaceListResponse } from '@/types/workspace';

const AUTH_USER = {
  sub: 'cognito-team-user',
  email: 'owner@businessos.io',
  name: 'Owner User',
  username: 'owner',
  emailVerified: true,
};

const TENANT_A = '11111111-1111-1111-1111-111111111111';
const TENANT_B = '22222222-2222-2222-2222-222222222222';
const OWNER_MEMBERSHIP_ID = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1';
const ADMIN_MEMBERSHIP_ID = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2';
const STAFF_MEMBERSHIP_ID = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa3';
const PENDING_INVITE_ID = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1';
const REVOKED_INVITE_ID = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2';

const SAMPLE_MEMBERS: TenantMember[] = [
  {
    membershipId: OWNER_MEMBERSHIP_ID,
    tenantId: TENANT_A,
    userId: 'user-owner',
    email: 'owner@businessos.io',
    name: 'Asha Owner',
    role: 'OWNER',
    status: 'ACTIVE',
    createdAt: '2026-11-28T09:00:00Z',
    updatedAt: '2026-11-28T09:00:00Z',
  },
  {
    membershipId: ADMIN_MEMBERSHIP_ID,
    tenantId: TENANT_A,
    userId: 'user-admin',
    email: 'admin@businessos.io',
    name: 'Ravi Admin',
    role: 'STAFF',
    status: 'ACTIVE',
    createdAt: '2026-11-28T10:00:00Z',
    updatedAt: '2026-11-28T10:00:00Z',
  },
  {
    membershipId: STAFF_MEMBERSHIP_ID,
    tenantId: TENANT_A,
    userId: 'user-staff',
    email: 'staff@businessos.io',
    name: 'Meera Staff',
    role: 'STAFF',
    status: 'SUSPENDED',
    createdAt: '2026-11-28T11:00:00Z',
    updatedAt: '2026-11-29T11:00:00Z',
  },
];

const SAMPLE_INVITATIONS: TenantInvitation[] = [
  {
    invitationId: PENDING_INVITE_ID,
    tenantId: TENANT_A,
    email: 'new.manager@example.com',
    role: 'STAFF',
    status: 'PENDING',
    expiresAt: '2026-12-07T10:00:00Z',
    invitedByUserId: 'user-owner',
    acceptedAt: null,
    acceptedByUserId: null,
    revokedAt: null,
    revokedByUserId: null,
    createdAt: '2026-11-30T10:00:00Z',
    updatedAt: '2026-11-30T10:00:00Z',
  },
  {
    invitationId: REVOKED_INVITE_ID,
    tenantId: TENANT_A,
    email: 'old.staff@example.com',
    role: 'STAFF',
    status: 'REVOKED',
    expiresAt: '2026-12-07T10:00:00Z',
    invitedByUserId: 'user-owner',
    acceptedAt: null,
    acceptedByUserId: null,
    revokedAt: '2026-11-30T12:00:00Z',
    revokedByUserId: 'user-owner',
    createdAt: '2026-11-30T09:00:00Z',
    updatedAt: '2026-11-30T12:00:00Z',
  },
];

const originalFetch = globalThis.fetch;
const originalDocument = (globalThis as { document?: unknown }).document;
const originalWindow = (globalThis as { window?: unknown }).window;

afterEach(() => {
  globalThis.fetch = originalFetch;
  if (originalDocument === undefined) {
    delete (globalThis as { document?: unknown }).document;
  } else {
    (globalThis as { document?: unknown }).document = originalDocument;
  }
  if (originalWindow === undefined) {
    delete (globalThis as { window?: unknown }).window;
  } else {
    (globalThis as { window?: unknown }).window = originalWindow;
  }
});

function createMockSessionStorage(): Storage {
  const store = new Map<string, string>();
  return {
    get length() {
      return store.size;
    },
    clear() {
      store.clear();
    },
    getItem(key: string) {
      return store.get(key) ?? null;
    },
    key(index: number) {
      return Array.from(store.keys())[index] ?? null;
    },
    removeItem(key: string) {
      store.delete(key);
    },
    setItem(key: string, value: string) {
      store.set(key, value);
    },
  };
}

function makeContext(role: TenantRole, tenantId = TENANT_A): TenantContext {
  return {
    tenantId,
    name: tenantId === TENANT_A ? 'Glow Studio' : 'Horizon Foods',
    businessType: 'SALON',
    role,
  };
}

function createAuthValue(overrides?: Partial<AuthContextValue>): AuthContextValue {
  return {
    user: AUTH_USER,
    isLoading: false,
    isAuthenticated: true,
    error: null,
    login: () => undefined,
    logout: async () => undefined,
    refreshUser: async () => AUTH_USER,
    ...overrides,
  };
}

function createSettledClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
        retryDelay: 0,
        retryOnMount: false,
        refetchOnMount: false,
        staleTime: 60 * 1000,
      },
      mutations: {
        retry: false,
      },
    },
  });
}

function seedTeamWorkspace(
  client: QueryClient,
  role: TenantRole,
  options?: {
    members?: TenantMember[];
    invitations?: TenantInvitation[];
  },
): void {
  const context = makeContext(role, TENANT_A);
  const workspaces: WorkspaceListResponse = {
    workspaces: [context],
  };

  client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, workspaces);
  client.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, context);

  if (options?.members) {
    client.setQueryData(
      tenantMembersQueryOptions(AUTH_USER.sub, TENANT_A, {}).queryKey,
      options.members,
    );
  }
  if (options?.invitations) {
    client.setQueryData(
      tenantInvitationsQueryOptions(AUTH_USER.sub, TENANT_A, {}, true).queryKey,
      options.invitations,
    );
  }
}

function renderTeamRoute(client: QueryClient): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={createAuthValue()}>
        <MemoryRouter initialEntries={[`/workspaces/${TENANT_A}/team`]}>
          <Routes>
            <Route element={<AppLayout />}>
              <Route path="/workspaces/:tenantId/team" element={<TeamPage />} />
            </Route>
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

function renderInvitationAcceptRoute(
  client: QueryClient,
  authValue: AuthContextValue,
): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={authValue}>
        <MemoryRouter initialEntries={['/invitations/accept']}>
          <Routes>
            <Route path="/invitations/accept" element={<InvitationAcceptPage />} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

function leadStatus(name: string, builtIn: 'NEW' | null) {
  return {
    id: name,
    name,
    category: 'OPEN' as const,
    builtIn,
    takesPayment: false,
    retired: false,
  };
}

describe('team management UI, invitation links & token preservation', () => {
  it('renders Team sidebar link, editable member controls, and invitations section for OWNER', () => {
    const client = createSettledClient();
    seedTeamWorkspace(client, 'OWNER', {
      members: SAMPLE_MEMBERS,
      invitations: SAMPLE_INVITATIONS,
    });

    const html = renderTeamRoute(client);
    assert.match(html, new RegExp(`href="/workspaces/${TENANT_A}/team"`));
    assert.match(html, /Team Members/);
    assert.match(html, /Asha Owner/);
    assert.match(html, /owner@businessos\.io/);
    assert.match(html, /Last active owner protected/);
    assert.match(html, /Ravi Admin/);
    assert.match(html, /Meera Staff/);
    assert.match(html, />Suspend</);
    assert.match(html, />Activate</);
    assert.match(html, /Invitations/);
    assert.match(html, /Invite member/);
    assert.match(html, /new\.manager@example\.com/);
    assert.match(html, /old\.staff@example\.com/);
    assert.match(html, />Revoke</);
    assert.doesNotMatch(html, /Read-only access/);
  });

  it('keeps team management to the owner and shows employees read-only', () => {
    const client = createSettledClient();
    seedTeamWorkspace(client, 'STAFF', {
      members: SAMPLE_MEMBERS,
      invitations: SAMPLE_INVITATIONS,
    });

    const html = renderTeamRoute(client);
    assert.match(html, /Read-only access: only the owner/);
    assert.match(html, /Asha Owner/);
    assert.doesNotMatch(html, /Invite member/);
    assert.doesNotMatch(html, /new\.manager@example\.com/);
    assert.doesNotMatch(html, />Suspend</);
    assert.doesNotMatch(html, />Activate</);
    assert.doesNotMatch(html, />Revoke</);

    assert.equal(canManageTeam('OWNER'), true);
    assert.equal(canManageTeam('STAFF'), false);
    assert.equal(countActiveOwners(SAMPLE_MEMBERS), 1);
    assert.equal(isLastActiveOwner(SAMPLE_MEMBERS[0], 1), true);
    assert.equal(isLastActiveOwner(SAMPLE_MEMBERS[0], 2), false);
  });

  it('lets the owner give roles, and shows the ones people hold', () => {
    const client = createSettledClient();
    const sales = { roleId: 'role-sales', name: 'Sales', permissions: [] };
    seedTeamWorkspace(client, 'OWNER', {
      members: [SAMPLE_MEMBERS[0], { ...SAMPLE_MEMBERS[2], roles: [sales] }],
      invitations: [],
    });
    client.setQueryData(staffRolesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, [sales]);

    const html = renderTeamRoute(client);
    assert.match(html, /Roles of /);
    assert.match(html, /type="checkbox" checked=""\/>Sales/);
  });

  it('tells an employee how much required training is left', () => {
    const client = createSettledClient();
    seedTeamWorkspace(client, 'STAFF');
    client.setQueryData(myTrainingQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, {
      done: 0,
      total: 2,
      requiredLeft: 2,
      steps: [],
    });

    const html = renderTeamRoute(client);
    assert.match(html, /required training/);
    assert.match(html, /\/training"/);
    assert.doesNotMatch(html, /\/academy"/);
  });

  it('opens a page to an employee only with the matching permission', () => {
    const menu = (permissions: TenantContext['permissions']) => {
      const client = createSettledClient();
      seedTeamWorkspace(client, 'STAFF');
      const context = { ...makeContext('STAFF'), permissions };
      client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
        workspaces: [context],
      });
      client.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, context);
      return renderTeamRoute(client);
    };

    assert.doesNotMatch(menu([]), /\/revenue"|\/progress"|\/roles"/);
    assert.match(menu(['REVENUE_VIEW']), /\/revenue"/);
    assert.doesNotMatch(menu(['REVENUE_VIEW']), /\/progress"|\/roles"/);
    assert.match(menu(['LEADS_VIEW_ALL']), /\/progress"/);
  });

  it('links the owner to each employee and marks unfinished onboarding', () => {
    const client = createSettledClient();
    seedTeamWorkspace(client, 'OWNER', {
      members: [SAMPLE_MEMBERS[0], { ...SAMPLE_MEMBERS[1], role: 'STAFF', onboardingPending: true }],
      invitations: [],
    });

    const html = renderTeamRoute(client);
    assert.match(html, new RegExp(`/team/${SAMPLE_MEMBERS[1].membershipId}"`));
    assert.match(html, /View details/);
    assert.match(html, /Onboarding not completed/);
  });

  it('opens an employee page with an editable form for the owner only', () => {
    const member: TenantMember = {
      ...SAMPLE_MEMBERS[1],
      role: 'STAFF',
      details: {
        firstName: 'Ravi',
        lastName: 'Shah',
        address: '1 MG Road',
        block: 'A',
        city: 'Surat',
        state: 'Gujarat',
        pincode: '395003',
        phone: '9876543210',
      },
    };
    const render = (role: TenantRole) => {
      const client = createSettledClient();
      seedTeamWorkspace(client, role);
      client.setQueryData(
        teamMemberQueryOptions(AUTH_USER.sub, TENANT_A, member.membershipId).queryKey,
        member,
      );
      return renderToStaticMarkup(
        <QueryClientProvider client={client}>
          <AuthContext.Provider value={createAuthValue()}>
            <MemoryRouter initialEntries={[`/workspaces/${TENANT_A}/team/${member.membershipId}`]}>
              <Routes>
                <Route
                  path="/workspaces/:tenantId/team/:membershipId"
                  element={<TeamMemberPage />}
                />
              </Routes>
            </MemoryRouter>
          </AuthContext.Provider>
        </QueryClientProvider>,
      );
    };

    const html = render('OWNER');
    assert.match(html, /value="9876543210"/);
    assert.match(html, /Save changes/);
    assert.doesNotMatch(render('STAFF'), /9876543210|Save changes/);
  });

  it('offers staff a check-in button and shows the times once recorded', () => {
    const render = (attendance: { checkInAt: string | null; checkOutAt: string | null }) => {
      const client = createSettledClient();
      seedTeamWorkspace(client, 'STAFF');
      client.setQueryData(myAttendanceQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, {
        ...attendance,
        timezone: 'Asia/Kolkata',
      });
      return renderTeamRoute(client);
    };

    assert.match(render({ checkInAt: null, checkOutAt: null }), />Check in</);
    const open = render({ checkInAt: '2026-12-29T03:35:00Z', checkOutAt: null });
    assert.match(open, /Checked in at 9:05/);
    assert.match(open, />Check out</);
    const done = render({ checkInAt: '2026-12-29T03:35:00Z', checkOutAt: '2026-12-29T12:30:00Z' });
    assert.match(done, /Checked out at 6:00/);
    // The button stays, ready for the next check-in.
    assert.match(done, />Check in</);
  });

  it('links staff to their own attendance and the owner to everyone’s', () => {
    const menu = (role: TenantRole) => {
      const client = createSettledClient();
      seedTeamWorkspace(client, role);
      return renderTeamRoute(client);
    };

    assert.match(menu('STAFF'), /My Attendance/);
    assert.doesNotMatch(menu('OWNER'), /My Attendance/);
  });

  it('takes only the cells that look like phone numbers from a spreadsheet', () => {
    const result = phoneCells([
      ['Sr', 'Name', 'Mobile'],
      [1, 'Asha', 9876500001],
      [2, null, '+91 98765-00002'],
    ]);

    assert.equal(result.text, '9876500001\n+91 98765-00002');
    assert.equal(result.ignored, 6);
  });

  it('lets only the owner upload and assign leads', () => {
    const render = (role: TenantRole) => {
      const client = createSettledClient();
      seedTeamWorkspace(client, role);
      client.setQueryData(
        leadListQueryOptions(AUTH_USER.sub, TENANT_A, { assignee: '', search: '', page: 0 })
          .queryKey,
        {
          content: [
            {
              id: 'lead-1',
              phone: '+919876500001',
              source: 'OWNER_UPLOAD' as const,
              status: leadStatus('New', 'NEW'),
              assignedMembershipId: null,
              assignedTo: null,
              customerId: 'customer-1',
              nextFollowUpDate: null,
              unansweredAttempts: 0,
              needsReview: false,
              createdAt: '2026-12-30T00:00:00Z',
            },
          ],
          page: 0,
          totalPages: 1,
          totalElements: 1,
        },
      );
      return renderToStaticMarkup(
        <QueryClientProvider client={client}>
          <AuthContext.Provider value={createAuthValue()}>
            <MemoryRouter initialEntries={[`/workspaces/${TENANT_A}/leads`]}>
              <Routes>
                <Route path="/workspaces/:tenantId/leads" element={<LeadsPage />} />
              </Routes>
            </MemoryRouter>
          </AuthContext.Provider>
        </QueryClientProvider>,
      );
    };

    const owner = render('OWNER');
    assert.match(owner, />Add lead</);
    assert.doesNotMatch(owner, />Generate</);
    assert.match(owner, /Select \+919876500001/);
    assert.match(owner, /leads\/lead-1/);
    assert.doesNotMatch(owner, /Leads per day/);
    const staff = render('STAFF');
    assert.match(staff, /My leads/);
    assert.match(staff, /\+919876500001/);
    assert.doesNotMatch(staff, />Add lead<|type="checkbox"|Assigned to/);
  });

  it('shows an employee the day’s calls with progress', () => {
    const client = createSettledClient();
    seedTeamWorkspace(client, 'STAFF');
    const lead = {
      id: 'lead-1',
      phone: '+919876500001',
      source: 'OWNER_UPLOAD' as const,
      status: leadStatus('Follow-up', null),
      assignedMembershipId: 'member-1',
      assignedTo: 'Ravi',
      customerId: 'customer-1',
      nextFollowUpDate: '2026-12-30',
      unansweredAttempts: 0,
      needsReview: false,
      createdAt: '2026-12-29T00:00:00Z',
    };
    client.setQueryData(todayQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, {
      date: '2026-12-30',
      total: 37,
      done: 12,
      items: [{ kind: 'FOLLOW_UP' as const, state: 'PENDING' as const, lead }],
    });

    const html = renderToStaticMarkup(
      <QueryClientProvider client={client}>
        <AuthContext.Provider value={createAuthValue()}>
          <MemoryRouter initialEntries={[`/workspaces/${TENANT_A}/today`]}>
            <Routes>
              <Route path="/workspaces/:tenantId/today" element={<TodayPage />} />
            </Routes>
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );

    assert.match(html, /12 of 37 done/);
    assert.match(html, /role="progressbar"/);
    assert.match(html, /Continue calling/);
    assert.match(html, /See past days/);
    assert.match(html, /\+919876500001/);
    assert.match(html, />Follow-up</);
    assert.match(html, /leads\/lead-1/);
  });

  it('shows the owner each employee’s day, and nobody else', () => {
    const render = (role: TenantRole) => {
      const client = createSettledClient();
      seedTeamWorkspace(client, role);
      client.setQueryData(teamProgressQueryOptions(AUTH_USER.sub, TENANT_A, '').queryKey, {
        date: '2026-12-30',
        today: '2026-12-30',
        timezone: 'Asia/Kolkata',
        employees: [
          {
            membershipId: 'member-1',
            name: 'Ravi Shah',
            checkInAt: '2026-12-30T03:35:00Z',
            checkOutAt: null,
            assigned: 80,
            done: 37,
            pending: 43,
            overdue: 2,
            converted: 3,
            calls: 41,
            outcomes: { NO_ANSWER: 12 },
          },
        ],
      });
      return renderToStaticMarkup(
        <QueryClientProvider client={client}>
          <AuthContext.Provider value={createAuthValue()}>
            <MemoryRouter initialEntries={[`/workspaces/${TENANT_A}/progress`]}>
              <Routes>
                <Route path="/workspaces/:tenantId/progress" element={<TeamProgressPage />} />
              </Routes>
            </MemoryRouter>
          </AuthContext.Provider>
        </QueryClientProvider>,
      );
    };

    const html = render('OWNER');
    assert.match(html, /Ravi Shah/);
    assert.match(html, /progress\/member-1\?date=2026-12-30/);
    assert.match(html, /No answer/);
    assert.match(html, /9:05/);
    assert.doesNotMatch(render('STAFF'), /Ravi Shah/);

    const client = createSettledClient();
    client.setQueryData(teamProgressQueryOptions(AUTH_USER.sub, TENANT_A, '').queryKey, {
      date: '2026-12-30',
      today: '2026-12-30',
      timezone: 'Asia/Kolkata',
      employees: [
        { name: 'Ravi', checkInAt: '2026-12-30T03:35:00Z', assigned: 80, done: 37, overdue: 2, converted: 3 },
        { name: 'Meena', checkInAt: null, assigned: 0, done: 0, overdue: 1, converted: 0 },
      ] as TeamProgress['employees'],
    });
    const summary = renderToStaticMarkup(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <OwnerSummary tenantId={TENANT_A} userSub={AUTH_USER.sub} />
        </MemoryRouter>
      </QueryClientProvider>,
    );
    assert.match(summary, /1 of 2/);
    assert.match(summary, /37 of 80/);
    assert.match(summary, /Not checked in yet: Meena/);

    const period = (total: number) => ({ total, points: [{ label: '9 am', amount: total }] });
    const chart = renderToStaticMarkup(
      <RevenueChart
        revenue={{
          date: '2026-12-30',
          today: '2026-12-30',
          timezone: 'Asia/Kolkata',
          day: period(1500),
          week: period(9000),
          month: period(40000),
          year: period(150000),
          payments: [],
        }}
      />,
    );
    for (const text of [/Today/, /This week/, /This month/, /This year/, /₹1,50,000/, /9 am: ₹1,500/]) {
      assert.match(chart, text);
    }
  });

  it('moves on to the next lead still to call, going round the list', () => {
    const item = (id: string, state: 'PENDING' | 'DONE') =>
      ({ state, lead: { id } }) as TodayList['items'][number];
    const list = {
      date: '2026-12-30',
      total: 3,
      done: 1,
      items: [item('a', 'PENDING'), item('b', 'DONE'), item('c', 'PENDING')],
    };

    assert.equal(nextPendingLead(list, 'a'), 'c');
    assert.equal(nextPendingLead(list, 'c'), 'a');
    assert.equal(nextPendingLead({ ...list, items: [item('a', 'DONE')] }, 'a'), null);
  });

  it('builds a UPI link for the plan and account the server gave', () => {
    const link = upiLink(
      { businessName: 'DK News', payeeName: 'A & Co', upiId: 'aco@okaxis' },
      { name: 'Yearly', amount: 29000 },
    );

    assert.equal(
      link,
      'upi://pay?pa=aco@okaxis&pn=A%20%26%20Co&am=29000.00&cu=INR&tn=DK%20News%20-%20Yearly',
    );
  });

  it('disables invitations query for employees and scopes team caches by tenant and user', () => {
    const staffInvOptions = tenantInvitationsQueryOptions(AUTH_USER.sub, TENANT_A, {}, false);
    assert.equal(staffInvOptions.enabled, false);

    const ownerInvOptions = tenantInvitationsQueryOptions(AUTH_USER.sub, TENANT_A, {}, true);
    assert.equal(ownerInvOptions.enabled, true);

    const client = createSettledClient();
    client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
      workspaces: [makeContext('OWNER', TENANT_A)],
    });
    client.setQueryData(
      tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      makeContext('OWNER', TENANT_A),
    );
    client.setQueryData(
      tenantMembersQueryOptions(AUTH_USER.sub, TENANT_A, {}).queryKey,
      SAMPLE_MEMBERS,
    );
    client.setQueryData(
      tenantMembersQueryOptions(AUTH_USER.sub, TENANT_B, {}).queryKey,
      SAMPLE_MEMBERS,
    );
    client.setQueryData(
      tenantInvitationsQueryOptions(AUTH_USER.sub, TENANT_A, {}, true).queryKey,
      SAMPLE_INVITATIONS,
    );

    invalidateTeamMembers(client, AUTH_USER.sub, TENANT_A);
    assert.equal(
      client.getQueryState(tenantMembersQueryOptions(AUTH_USER.sub, TENANT_A, {}).queryKey)
        ?.isInvalidated,
      true,
    );
    assert.equal(
      client.getQueryState(tenantMembersQueryOptions(AUTH_USER.sub, TENANT_B, {}).queryKey)
        ?.isInvalidated,
      false,
    );

    invalidateTeamInvitations(client, AUTH_USER.sub, TENANT_A);
    assert.equal(
      client.getQueryState(
        tenantInvitationsQueryOptions(AUTH_USER.sub, TENANT_A, {}, true).queryKey,
      )?.isInvalidated,
      true,
    );

    invalidateAfterInvitationAcceptance(client, AUTH_USER.sub, TENANT_A);
    // The stale business list is dropped, so it cannot skip the new employee past onboarding.
    assert.equal(client.getQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey), undefined);
    assert.equal(
      client.getQueryState(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey)
        ?.isInvalidated,
      true,
    );
    assert.notDeepEqual(
      teamKeys.members(AUTH_USER.sub, TENANT_A, { status: 'ACTIVE' }),
      teamKeys.members(AUTH_USER.sub, TENANT_A, {}),
    );
  });

  it('validates invite form, formats fragment invite URLs, and sends CSRF tokens across team APIs', async () => {
    const valid = validateInviteForm('  New.Staff@Example.COM  ', ['role-sales']);
    assert.equal(valid.valid, true);
    if (valid.valid) {
      assert.equal(valid.payload.email, 'new.staff@example.com');
      assert.deepEqual(valid.payload.roleIds, ['role-sales']);
    }
    assert.equal(validateInviteForm('invalid-email', []).valid, false);

    // Base URL resolution for local dev vs production & fragment token link generation
    assert.equal(env.frontendBaseUrl, 'http://localhost:5173');
    assert.equal(
      resolveFrontendBaseUrl('http://localhost:5173', 'https://localhost:5173'),
      'http://localhost:5173',
    );
    assert.equal(
      resolveFrontendBaseUrl(undefined, 'https://localhost:5173'),
      'http://localhost:5173',
    );
    assert.equal(
      resolveFrontendBaseUrl(undefined, 'https://127.0.0.1:5173'),
      'http://127.0.0.1:5173',
    );
    assert.equal(resolveFrontendBaseUrl(undefined, undefined), 'http://localhost:5173');
    assert.equal(
      resolveFrontendBaseUrl('  https://app.businessos.io/  ', 'http://localhost:5173'),
      'https://app.businessos.io',
    );
    assert.equal(
      resolveFrontendBaseUrl(undefined, 'https://portal.businessos.io'),
      'https://portal.businessos.io',
    );

    const localInviteUrl = buildInvitationAcceptUrl(
      resolveFrontendBaseUrl('http://localhost:5173', 'https://localhost:5173'),
      'tok+1/2=3',
    );
    assert.equal(localInviteUrl, 'http://localhost:5173/invitations/accept#token=tok%2B1%2F2%3D3');
    assert.equal(localInviteUrl.includes('?token='), false);

    const prodInviteUrl = buildInvitationAcceptUrl(
      resolveFrontendBaseUrl('https://app.businessos.io/', undefined),
      'tok+1/2=3',
    );
    assert.equal(
      prodInviteUrl,
      'https://app.businessos.io/invitations/accept#token=tok%2B1%2F2%3D3',
    );
    assert.equal(prodInviteUrl.includes('?token='), false);

    const calls: Array<{ url: string; method: string; csrf: string | null; body: unknown }> = [];
    (globalThis as { document?: { cookie: string } }).document = {
      cookie: 'XSRF-TOKEN=xsrf-team-token',
    };

    globalThis.fetch = (async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';
      const headers = new Headers(init?.headers);
      const body = typeof init?.body === 'string' ? JSON.parse(init.body) : null;
      calls.push({ url, method, csrf: headers.get('X-XSRF-TOKEN'), body });

      if (url.includes(`/api/tenants/${TENANT_A}/members?status=ACTIVE`)) {
        return new Response(JSON.stringify(SAMPLE_MEMBERS), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith(`/api/tenants/${TENANT_A}/members/${STAFF_MEMBERSHIP_ID}/role`)) {
        return new Response(JSON.stringify({ ...SAMPLE_MEMBERS[2], role: 'OWNER' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith(`/api/tenants/${TENANT_A}/members/${STAFF_MEMBERSHIP_ID}/status`)) {
        return new Response(JSON.stringify({ ...SAMPLE_MEMBERS[2], status: 'ACTIVE' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.includes(`/api/tenants/${TENANT_A}/invitations?status=PENDING`)) {
        return new Response(JSON.stringify([SAMPLE_INVITATIONS[0]]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith(`/api/tenants/${TENANT_A}/invitations`) && method === 'POST') {
        return new Response(
          JSON.stringify({
            ...SAMPLE_INVITATIONS[0],
            invitationToken: 'raw-once-token',
          }),
          {
            status: 201,
            headers: { 'Content-Type': 'application/json' },
          },
        );
      }
      if (url.endsWith(`/api/tenants/${TENANT_A}/invitations/${PENDING_INVITE_ID}/revoke`)) {
        return new Response(JSON.stringify({ ...SAMPLE_INVITATIONS[0], status: 'REVOKED' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith('/api/invitations/inspect')) {
        return new Response(
          JSON.stringify({
            tenantName: 'Glow Studio',
            email: 'new.staff@example.com',
            role: 'STAFF',
            status: 'PENDING',
            expiresAt: '2026-12-07T10:00:00Z',
          }),
          {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          },
        );
      }
      if (url.endsWith('/api/invitations/accept')) {
        return new Response(
          JSON.stringify({
            workspace: makeContext('STAFF', TENANT_A),
            membershipId: STAFF_MEMBERSHIP_ID,
            membershipStatus: 'ACTIVE',
            invitationId: PENDING_INVITE_ID,
            acceptedAt: '2026-11-30T14:00:00Z',
          }),
          {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          },
        );
      }

      return new Response(JSON.stringify({ detail: 'Not found' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    await listTenantMembers(TENANT_A, { status: 'ACTIVE' });
    await updateTenantMemberRole(TENANT_A, STAFF_MEMBERSHIP_ID, { role: 'OWNER' });
    await updateTenantMemberStatus(TENANT_A, STAFF_MEMBERSHIP_ID, { status: 'ACTIVE' });
    await listTenantInvitations(TENANT_A, { status: 'PENDING' });
    const created = await createTenantInvitation(TENANT_A, {
      email: 'new.manager@example.com',
      roleIds: ['role-sales'],
    });
    assert.equal(created.invitationToken, 'raw-once-token');
    await revokeTenantInvitation(TENANT_A, PENDING_INVITE_ID);
    const inspected = await inspectInvitation('raw-once-token');
    assert.equal(inspected.tenantName, 'Glow Studio');
    const accepted = await acceptInvitation('raw-once-token');
    assert.equal(accepted.workspace.tenantId, TENANT_A);

    assert.match(calls[0].url, /members\?status=ACTIVE$/);
    assert.equal(calls[1].method, 'PATCH');
    assert.equal(calls[1].csrf, 'xsrf-team-token');
    assert.equal(calls[2].method, 'PATCH');
    assert.equal(calls[2].csrf, 'xsrf-team-token');
    assert.match(calls[3].url, /invitations\?status=PENDING$/);
    assert.equal(calls[4].method, 'POST');
    assert.equal(calls[4].csrf, 'xsrf-team-token');
    assert.equal(calls[5].method, 'POST');
    assert.equal(calls[5].csrf, 'xsrf-team-token');
    assert.equal(calls[6].method, 'POST');
    assert.equal(calls[6].csrf, 'xsrf-team-token');
    assert.deepEqual(calls[6].body, { token: 'raw-once-token' });
    assert.equal(calls[7].method, 'POST');
    assert.equal(calls[7].csrf, 'xsrf-team-token');
    assert.deepEqual(calls[7].body, { token: 'raw-once-token' });
  });

  it('preserves fragment token in sessionStorage across Cognito login, scrubs URL hash, and cleans up', () => {
    const sessionStorage = createMockSessionStorage();
    let currentHash = '#token=secure-invite-token-abc';
    const replacedUrls: string[] = [];

    (globalThis as { window?: unknown }).window = {
      sessionStorage,
      location: {
        pathname: '/invitations/accept',
        search: '',
        get hash() {
          return currentHash;
        },
      },
      history: {
        replaceState: (_data: unknown, _title: string, url: string) => {
          replacedUrls.push(url);
          currentHash = '';
        },
      },
    };

    assert.equal(extractInvitationTokenFromHash('#token=hello%2Bworld'), 'hello+world');
    const resolved = resolveAndPreserveInvitationToken();
    assert.equal(resolved, 'secure-invite-token-abc');
    assert.deepEqual(replacedUrls, ['/invitations/accept']);
    assert.equal(readPendingInvitationToken(), 'secure-invite-token-abc');

    // After Cognito login redirects back to '/', WorkspaceEntryPage does NOT load workspaces or
    // redirect to onboarding when a pending invitation token exists; it navigates to /invitations/accept.
    const client = createSettledClient();
    const entryWithPendingTokenHtml = renderToStaticMarkup(
      <QueryClientProvider client={client}>
        <AuthContext.Provider value={createAuthValue()}>
          <MemoryRouter initialEntries={['/']}>
            <Routes>
              <Route path="/" element={<WorkspaceEntryPage />} />
            </Routes>
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );
    assert.equal(entryWithPendingTokenHtml, '');

    // Once cleared after acceptance/cancellation/invalidity, normal entry routing resumes
    clearPendingInvitationToken();
    assert.equal(readPendingInvitationToken(), null);

    const entryAfterClearPendingHtml = renderToStaticMarkup(
      <QueryClientProvider client={client}>
        <AuthContext.Provider value={createAuthValue()}>
          <MemoryRouter initialEntries={['/']}>
            <Routes>
              <Route path="/" element={<WorkspaceEntryPage />} />
            </Routes>
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );
    assert.match(entryAfterClearPendingHtml, /Loading your workspaces\.\.\./);
  });

  it('renders unauthenticated, authenticated, mismatched-email, and invalid/expired invitation acceptance views', async () => {
    const sessionStorage = createMockSessionStorage();
    (globalThis as { window?: unknown }).window = {
      sessionStorage,
      location: {
        pathname: '/invitations/accept',
        search: '',
        hash: '',
      },
      history: {
        replaceState: () => undefined,
      },
    };

    // Missing token view
    const emptyClient = createSettledClient();
    const missingTokenHtml = renderInvitationAcceptRoute(
      emptyClient,
      createAuthValue({ isAuthenticated: false, user: null }),
    );
    assert.match(missingTokenHtml, /No invitation token was found/);

    storePendingInvitationToken('valid-token-xyz');

    const pendingInspection: InvitationInspection = {
      tenantName: 'Glow Studio',
      email: 'staff@example.com',
      role: 'STAFF',
      status: 'PENDING',
      expiresAt: '2026-12-07T10:00:00Z',
    };

    // Unauthenticated preview shows the business name and Continue
    const unauthClient = createSettledClient();
    unauthClient.setQueryData(['invitationInspection', 'valid-token-xyz'], pendingInspection);
    const unauthHtml = renderInvitationAcceptRoute(
      unauthClient,
      createAuthValue({ isAuthenticated: false, user: null }),
    );
    assert.match(unauthHtml, /Glow Studio/);
    assert.match(unauthHtml, /staff@example\.com/);
    assert.match(unauthHtml, /Continue/);

    // Authenticated with matching email shows only Continue
    const matchClient = createSettledClient();
    matchClient.setQueryData(['invitationInspection', 'valid-token-xyz'], pendingInspection);
    const matchHtml = renderInvitationAcceptRoute(
      matchClient,
      createAuthValue({
        isAuthenticated: true,
        user: { ...AUTH_USER, email: 'STAFF@example.com' },
      }),
    );
    assert.match(matchHtml, /Glow Studio/);
    assert.match(matchHtml, /Continue/);
    assert.doesNotMatch(matchHtml, /Cancel/);
    assert.doesNotMatch(matchHtml, /does not match/);

    // Authenticated with wrong email warns user clearly
    const mismatchHtml = renderInvitationAcceptRoute(
      matchClient,
      createAuthValue({
        isAuthenticated: true,
        user: { ...AUTH_USER, email: 'other@example.com' },
      }),
    );
    assert.match(mismatchHtml, /does not match the invited email/);

    // Expired invitation view
    const expiredClient = createSettledClient();
    expiredClient.setQueryData(['invitationInspection', 'valid-token-xyz'], {
      ...pendingInspection,
      status: 'EXPIRED',
    } satisfies InvitationInspection);
    const expiredHtml = renderInvitationAcceptRoute(
      expiredClient,
      createAuthValue({ isAuthenticated: true }),
    );
    assert.match(expiredHtml, /This invitation has expired/);
    assert.doesNotMatch(expiredHtml, /Continue/);

    // Invalid (404) inspect error view
    const errorClient = createSettledClient();
    await assert.rejects(() =>
      errorClient.fetchQuery({
        queryKey: ['invitationInspection', 'valid-token-xyz'],
        queryFn: async () => {
          throw { status: 404, message: 'Invitation not found' };
        },
        retry: false,
      }),
    );
    const invalidHtml = renderInvitationAcceptRoute(
      errorClient,
      createAuthValue({ isAuthenticated: false, user: null }),
    );
    assert.match(invalidHtml, /Invitation not found/);

    clearPendingInvitationToken();
  });

  it('handles 403, 409, and 401 team mutation errors cleanly', async () => {
    const client = createSettledClient();
    let refreshed = false;

    const forbiddenMsg = await handleTeamMutationError(
      { status: 403, message: 'Admins cannot modify owner memberships' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => AUTH_USER,
      'Fallback',
    );
    assert.match(forbiddenMsg, /Admins cannot modify owner memberships/);

    const conflictMsg = await handleTeamMutationError(
      { status: 409, message: 'Cannot demote the last active owner of the tenant' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => AUTH_USER,
      'Fallback',
    );
    assert.match(conflictMsg, /last active owner/);

    const unauthorizedMsg = await handleTeamMutationError(
      { status: 401, message: 'Unauthorized' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => {
        refreshed = true;
        return null;
      },
      'Fallback',
    );
    assert.match(unauthorizedMsg, /session has expired/i);
    assert.equal(refreshed, true);
  });
});
