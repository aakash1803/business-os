import { featureFlags } from '@/lib/features';
import { setupTabs } from '@/components/layout/setup-tabs';
import { onboardingStatusQueryOptions } from '@/features/workspaces/onboarding-query';
import type { OnboardingStatus } from '@/types/workspace';
import { OnboardingGate } from '@/features/workspaces/OnboardingGate';
import { pendingInvitationsQueryOptions } from '@/features/workspaces/workspace-query';
import assert from 'node:assert/strict';
import { afterEach, describe, it } from 'node:test';
import { MutationObserver, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import {
  applyCreatedWorkspaceAndNavigate,
  formatCreateBusinessError,
  handleCreateWorkspaceError,
  MAX_BUSINESS_NAME_LENGTH,
  validateOnboardingForm,
} from '@/features/workspaces/onboarding';
import {
  tenantConfigurationQueryOptions,
  tenantContextQueryOptions,
  tenantProfileQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import {
  canManageTenantSettings,
  findWorkspaceByTenantId,
  formatBusinessType,
  formatTenantRole,
  resolveWorkspaceRoute,
  retryWorkspaceQuery,
} from '@/features/workspaces/workspace-state';
import { WorkspaceEntryPage } from '@/features/workspaces/WorkspaceEntryPage';
import { WorkspaceOnboardingPage } from '@/features/workspaces/WorkspaceOnboardingPage';
import { WorkspaceSelectorPage } from '@/features/workspaces/WorkspaceSelectorPage';
import {
  WorkspaceErrorState,
  WorkspaceLoadingState,
} from '@/features/workspaces/WorkspaceStateScreen';
import { shouldRetryQuery } from '@/lib/errors';
import { queryClient as appQueryClient } from '@/lib/query-client';
import {
  createWorkspace,
  getTenantConfiguration,
  getTenantContext,
  getTenantProfile,
  getWorkspaces,
  updateTenantConfiguration,
  updateTenantProfile,
} from '@/services/workspace-service';
import type { ApiError } from '@/types/common';
import type {
  TenantConfiguration,
  TenantProfile,
  WorkspaceListResponse,
  WorkspaceSummary,
} from '@/types/workspace';

// These tests cover the screens as released.
featureFlags.operatingSchedule = true;
featureFlags.capabilities = true;

const AUTH_USER = {
  sub: 'cognito-sub-user-1',
  email: 'founder@businessos.io',
  name: 'Founder',
  username: 'founder',
  emailVerified: true,
};

const WORKSPACE_ONE: WorkspaceSummary = {
  tenantId: '11111111-1111-1111-1111-111111111111',
  name: 'Glow Studio',
  businessType: 'SALON',
  role: 'OWNER',
};

const WORKSPACE_TWO: WorkspaceSummary = {
  tenantId: '22222222-2222-2222-2222-222222222222',
  name: 'Daily Dabba',
  businessType: 'TIFFIN',
  role: 'STAFF',
};

const originalFetch = globalThis.fetch;

afterEach(() => {
  globalThis.fetch = originalFetch;
});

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

function renderWithAppLayout(
  initialEntry: string,
  queryClient: QueryClient,
  authValue: AuthContextValue = createAuthValue(),
): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider value={authValue}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<AppLayout />}>
              <Route path="/" element={<WorkspaceEntryPage />} />
              <Route path="/onboarding" element={<WorkspaceOnboardingPage />} />
              <Route path="/workspaces" element={<WorkspaceSelectorPage />} />
              <Route path="/workspaces/:tenantId" element={<DashboardPage />} />
            </Route>
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

function createQueryClientWithData(workspaces: WorkspaceSummary[]): QueryClient {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const response: WorkspaceListResponse = { workspaces };
  client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, response);
  return client;
}

function renderProtectedView(
  initialEntry: string,
  queryClient: QueryClient,
  authValue: AuthContextValue = createAuthValue(),
): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider value={authValue}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route path="/" element={<WorkspaceEntryPage />} />
            <Route path="/onboarding" element={<WorkspaceOnboardingPage />} />
            <Route path="/workspaces" element={<WorkspaceSelectorPage />} />
            <Route path="/workspaces/:tenantId" element={<DashboardPage />} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

describe('workspace-service and query configuration', () => {
  it('calls GET /api/workspaces with HttpOnly session credentials', async () => {
    let capturedUrl = '';
    let capturedInit: RequestInit | undefined;

    globalThis.fetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
      capturedUrl = String(input);
      capturedInit = init;
      return new Response(JSON.stringify({ workspaces: [WORKSPACE_ONE] }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const result = await getWorkspaces();

    assert.equal(capturedUrl, 'http://localhost:8080/api/workspaces');
    assert.equal(capturedInit?.credentials, 'include');
    assert.equal(capturedInit?.method, 'GET');
    assert.deepEqual(result.workspaces, [WORKSPACE_ONE]);
  });

  it('throws ApiError when GET /api/workspaces returns an error response', async () => {
    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ message: 'Session expired' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    await assert.rejects(
      () => getWorkspaces(),
      (err: unknown) => {
        const apiError = err as ApiError;
        return apiError.status === 401 && apiError.message === 'Session expired';
      },
    );
  });

  it('disables workspace query when user is unauthenticated and scopes cache key per user', async () => {
    const unauthenticatedOptions = workspacesQueryOptions(null);
    assert.equal(unauthenticatedOptions.enabled, false);

    const authenticatedOptions = workspacesQueryOptions(AUTH_USER.sub);
    assert.equal(authenticatedOptions.enabled, true);
    assert.deepEqual(authenticatedOptions.queryKey, ['workspaces', AUTH_USER.sub]);

    let fetchCalls = 0;
    globalThis.fetch = (async () => {
      fetchCalls += 1;
      return new Response(JSON.stringify({ workspaces: [WORKSPACE_ONE, WORKSPACE_TWO] }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const payload = await queryClient.fetchQuery(authenticatedOptions);
    assert.equal(fetchCalls, 1);
    assert.deepEqual(payload.workspaces, [WORKSPACE_ONE, WORKSPACE_TWO]);
  });

  it('does not automatically retry 401 or 403 responses while preserving transient retry', async () => {
    assert.equal(appQueryClient.getDefaultOptions().queries?.retry, shouldRetryQuery);
    assert.equal(shouldRetryQuery(0, { status: 401, message: 'Unauthorized' }), false);
    assert.equal(shouldRetryQuery(0, { status: 403, message: 'Forbidden' }), false);
    assert.equal(shouldRetryQuery(0, { status: 500, message: 'Server error' }), true);
    assert.equal(shouldRetryQuery(1, { status: 500, message: 'Server error' }), false);

    // 401: zero automatic retries (only 1 request)
    let unauthorizedCalls = 0;
    globalThis.fetch = (async () => {
      unauthorizedCalls += 1;
      return new Response(JSON.stringify({ message: 'Session expired' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const unauthorizedClient = new QueryClient({
      defaultOptions: { queries: { retryDelay: 0 } },
    });
    await assert.rejects(() =>
      unauthorizedClient.fetchQuery(workspacesQueryOptions(AUTH_USER.sub)),
    );
    assert.equal(unauthorizedCalls, 1);

    // 403: zero automatic retries (only 1 request)
    let forbiddenCalls = 0;
    globalThis.fetch = (async () => {
      forbiddenCalls += 1;
      return new Response(JSON.stringify({ message: 'Forbidden' }), {
        status: 403,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const forbiddenClient = new QueryClient({
      defaultOptions: { queries: { retryDelay: 0 } },
    });
    await assert.rejects(() =>
      forbiddenClient.fetchQuery(workspacesQueryOptions(AUTH_USER.sub)),
    );
    assert.equal(forbiddenCalls, 1);

    // 500 transient failure: preserves 1 automatic retry (2 total requests)
    let transientCalls = 0;
    globalThis.fetch = (async () => {
      transientCalls += 1;
      return new Response(JSON.stringify({ message: 'Temporary error' }), {
        status: 500,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const transientClient = new QueryClient({
      defaultOptions: { queries: { retryDelay: 0 } },
    });
    await assert.rejects(() =>
      transientClient.fetchQuery(workspacesQueryOptions(AUTH_USER.sub)),
    );
    assert.equal(transientCalls, 2);
  });
});

describe('workspace route resolution and retry helpers', () => {
  it('resolves empty, single, and multiple workspace lists deterministically', () => {
    assert.deepEqual(resolveWorkspaceRoute([]), {
      kind: 'empty',
      redirectTo: '/onboarding',
    });

    assert.deepEqual(resolveWorkspaceRoute([WORKSPACE_ONE]), {
      kind: 'single',
      workspace: WORKSPACE_ONE,
      redirectTo: `/workspaces/${WORKSPACE_ONE.tenantId}`,
    });

    assert.deepEqual(resolveWorkspaceRoute([WORKSPACE_ONE, WORKSPACE_TWO]), {
      kind: 'multiple',
      redirectTo: '/workspaces',
    });
  });

  it('finds workspace by explicit tenantId and formats labels', () => {
    assert.equal(
      findWorkspaceByTenantId([WORKSPACE_ONE, WORKSPACE_TWO], WORKSPACE_TWO.tenantId),
      WORKSPACE_TWO,
    );
    assert.equal(findWorkspaceByTenantId([WORKSPACE_ONE], 'missing-tenant'), null);
    assert.equal(formatBusinessType('SALON'), 'Salon');
    assert.equal(formatBusinessType('TIFFIN'), 'Tiffin');
    assert.equal(formatTenantRole('OWNER'), 'Owner');
    assert.equal(formatTenantRole('STAFF'), 'Employee');
  });

  it('handles 401 manual retry cleanly for expired, valid, and failing refreshUser sessions', async () => {
    const calls: string[] = [];

    // 401 + expired session (refreshUser -> null): do not call refetch
    await retryWorkspaceQuery(
      { status: 401, message: 'Unauthorized' },
      async () => {
        calls.push('refetch');
      },
      async () => {
        calls.push('refreshUser');
        return null;
      },
    );
    assert.deepEqual(calls, ['refreshUser']);

    // 401 + valid session (refreshUser -> AuthUser): refetch workspaces
    calls.length = 0;
    await retryWorkspaceQuery(
      { status: 401, message: 'Unauthorized' },
      async () => {
        calls.push('refetch');
      },
      async () => {
        calls.push('refreshUser');
        return AUTH_USER;
      },
    );
    assert.deepEqual(calls, ['refreshUser', 'refetch']);

    // 401 + refreshUser network/server error: resolve without unhandled rejection and do not refetch
    calls.length = 0;
    let unhandledRejectionCount = 0;
    const onUnhandledRejection = () => {
      unhandledRejectionCount += 1;
    };
    process.on('unhandledRejection', onUnhandledRejection);
    try {
      await retryWorkspaceQuery(
        { status: 401, message: 'Unauthorized' },
        async () => {
          calls.push('refetch');
        },
        async () => {
          calls.push('refreshUserError');
          throw new Error('Network error during refreshUser');
        },
      );
      await new Promise((resolve) => setTimeout(resolve, 0));
    } finally {
      process.off('unhandledRejection', onUnhandledRejection);
    }
    assert.deepEqual(calls, ['refreshUserError']);
    assert.equal(unhandledRejectionCount, 0);

    // Non-401 (e.g., 500): skips refreshUser and refetches directly
    calls.length = 0;
    await retryWorkspaceQuery(
      { status: 500, message: 'Server error' },
      async () => {
        calls.push('refetch');
      },
      async () => {
        calls.push('refreshUser');
        return AUTH_USER;
      },
    );
    assert.deepEqual(calls, ['refetch']);
  });
});

describe('workspace UI states', () => {
  it('renders loading UI while workspace query is pending without flashing wrong screens', () => {
    const pendingClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });

    const entryHtml = renderProtectedView('/', pendingClient);
    assert.match(entryHtml, /Loading your workspaces\.\.\./);
    assert.doesNotMatch(entryHtml, /Create your first business/);
    assert.doesNotMatch(entryHtml, /Select a workspace/);

    const tenantHtml = renderProtectedView(`/workspaces/${WORKSPACE_ONE.tenantId}`, pendingClient);
    assert.match(tenantHtml, /Loading workspace\.\.\./);
    assert.doesNotMatch(tenantHtml, /Workspace unavailable/);

    const standaloneLoading = renderToStaticMarkup(<WorkspaceLoadingState />);
    assert.match(standaloneLoading, /role="status"/);
  });

  it('renders error UI with message and retry button', async () => {
    const html = renderToStaticMarkup(
      <WorkspaceErrorState error={{ status: 503, message: 'Service unavailable' }} onRetry={() => undefined} />,
    );

    assert.match(html, /role="alert"/);
    assert.match(html, /Unable to load workspaces/);
    assert.match(html, /Service unavailable/);
    assert.match(html, /Retry/);

    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ message: 'Database unavailable' }), {
        status: 503,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    const errorClient = new QueryClient({
      defaultOptions: { queries: { retryDelay: 0, retryOnMount: false } },
    });
    await assert.rejects(() =>
      errorClient.fetchQuery({ ...workspacesQueryOptions(AUTH_USER.sub), retry: false }),
    );

    const pageHtml = renderProtectedView('/', errorClient);
    assert.match(pageHtml, /Unable to load workspaces/);
    assert.match(pageHtml, /Database unavailable/);
    assert.match(pageHtml, /Retry/);
  });

  it('renders onboarding form screen for empty and existing workspace states', () => {
    const emptyClient = createQueryClientWithData([]);
    const emptyHtml = renderProtectedView('/onboarding', emptyClient);

    assert.match(emptyHtml, /Create your first business/);
    assert.match(emptyHtml, /Business name/);
    for (const label of ['Owner name', 'Mobile number', 'Business address', 'City', 'State', 'Pincode', 'GST number', 'PAN card number', 'Aadhaar card number']) {
      assert.match(emptyHtml, new RegExp(label));
    }
    assert.doesNotMatch(emptyHtml, /Business type|Tiffin/);
    assert.match(emptyHtml, /Create business/);
    assert.doesNotMatch(emptyHtml, /Back to workspaces/);

    const existingClient = createQueryClientWithData([WORKSPACE_ONE]);
    const existingHtml = renderProtectedView('/onboarding', existingClient);

    assert.match(existingHtml, /Create a new business/);
    assert.match(existingHtml, /Back to workspaces/);
  });

  it('renders workspace selection screen for single and multiple businesses with Create Another Business action', () => {
    const singleClient = createQueryClientWithData([WORKSPACE_ONE]);
    const singleSelectorHtml = renderProtectedView('/workspaces', singleClient);

    assert.match(singleSelectorHtml, /Select a workspace/);
    assert.match(singleSelectorHtml, /Glow Studio/);
    assert.match(singleSelectorHtml, new RegExp(`href="/workspaces/${WORKSPACE_ONE.tenantId}"`));
    assert.match(singleSelectorHtml, /href="\/onboarding"[^>]*>.*Create Another Business/);

    const multiClient = createQueryClientWithData([WORKSPACE_ONE, WORKSPACE_TWO]);
    const html = renderProtectedView('/workspaces', multiClient);

    assert.match(html, /Select a workspace/);
    assert.match(html, /Glow Studio/);
    assert.match(html, /Daily Dabba/);
    assert.match(html, new RegExp(`/workspaces/${WORKSPACE_ONE.tenantId}`));
    assert.match(html, new RegExp(`/workspaces/${WORKSPACE_TWO.tenantId}`));
    assert.match(html, /href="\/onboarding"[^>]*>.*Create Another Business/);

    const onboardingHtml = renderProtectedView('/onboarding', multiClient);
    assert.match(onboardingHtml, /Create a new business/);
    assert.match(onboardingHtml, /href="\/workspaces"[^>]*>.*Back to workspaces/);
    assert.match(onboardingHtml, /Create business/);
  });

  it('always renders Workspaces navigation item linking to /workspaces in AppLayout across zero, single, and multiple workspaces', () => {
    const emptyHtml = renderWithAppLayout('/onboarding', createQueryClientWithData([]));
    assert.match(emptyHtml, /href="\/workspaces"[^>]*>.*Workspaces/);

    const singleWorkspaceHtml = renderWithAppLayout(
      `/workspaces/${WORKSPACE_ONE.tenantId}`,
      createQueryClientWithData([WORKSPACE_ONE]),
    );
    assert.match(singleWorkspaceHtml, /href="\/workspaces"[^>]*>.*Workspaces/);
    assert.match(singleWorkspaceHtml, />Dashboard</);
    assert.match(singleWorkspaceHtml, />Customers</);
    // Business settings is a tab inside Setup, which opens on it.
    assert.match(singleWorkspaceHtml, /\/settings"[^>]*>.*Setup</);

    const multiWorkspaceHtml = renderWithAppLayout(
      `/workspaces/${WORKSPACE_TWO.tenantId}`,
      createQueryClientWithData([WORKSPACE_ONE, WORKSPACE_TWO]),
    );
    assert.match(multiWorkspaceHtml, /href="\/workspaces"[^>]*>.*Workspaces/);
  });

  it('preserves automatic root entry routing for zero, single, and multiple workspaces', () => {
    // WorkspaceEntryPage renders <Navigate> (empty SSR markup) using resolveWorkspaceRoute,
    // while /workspaces only redirects on zero workspaces and renders selector for 1+.
    assert.equal(renderProtectedView('/', createQueryClientWithData([])), '');
    assert.equal(renderProtectedView('/', createQueryClientWithData([WORKSPACE_ONE])), '');
    assert.equal(
      renderProtectedView('/', createQueryClientWithData([WORKSPACE_ONE, WORKSPACE_TWO])),
      '',
    );
    assert.equal(renderProtectedView('/workspaces', createQueryClientWithData([])), '');

    assert.deepEqual(resolveWorkspaceRoute([]), {
      kind: 'empty',
      redirectTo: '/onboarding',
    });
    assert.deepEqual(resolveWorkspaceRoute([WORKSPACE_ONE]), {
      kind: 'single',
      workspace: WORKSPACE_ONE,
      redirectTo: `/workspaces/${WORKSPACE_ONE.tenantId}`,
    });
    assert.deepEqual(resolveWorkspaceRoute([WORKSPACE_ONE, WORKSPACE_TWO]), {
      kind: 'multiple',
      redirectTo: '/workspaces',
    });
  });

  it('renders explicit tenant dashboard for single workspace and handles unknown tenantId safely', () => {
    const singleClient = createQueryClientWithData([WORKSPACE_ONE]);
    const singleHtml = renderProtectedView(`/workspaces/${WORKSPACE_ONE.tenantId}`, singleClient);

    assert.match(singleHtml, /Glow Studio/);
    assert.match(singleHtml, new RegExp(WORKSPACE_ONE.tenantId));
    assert.match(singleHtml, /Salon/);
    assert.match(singleHtml, /Owner/);
    assert.doesNotMatch(singleHtml, /Switch workspace/);

    const multiClient = createQueryClientWithData([WORKSPACE_ONE, WORKSPACE_TWO]);
    const multiTenantHtml = renderProtectedView(`/workspaces/${WORKSPACE_TWO.tenantId}`, multiClient);
    assert.match(multiTenantHtml, /Daily Dabba/);
    assert.match(multiTenantHtml, /Switch workspace/);
    assert.match(multiTenantHtml, /href="\/workspaces"/);

    const unknownTenantHtml = renderProtectedView('/workspaces/99999999-9999-9999-9999-999999999999', multiClient);
    assert.match(unknownTenantHtml, /Workspace unavailable/);
    assert.match(unknownTenantHtml, /Back to workspaces/);
  });

  it('hides cached workspace metadata and navigation links in AppLayout when query enters error state', async () => {
    const client = new QueryClient({
      defaultOptions: {
        queries: { retryDelay: 0, retryOnMount: false, refetchOnMount: false, staleTime: 60 * 1000 },
      },
    });
    const response: WorkspaceListResponse = { workspaces: [WORKSPACE_ONE, WORKSPACE_TWO] };
    client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, response);

    const healthyHtml = renderWithAppLayout(`/workspaces/${WORKSPACE_ONE.tenantId}`, client);
    assert.match(healthyHtml, /Glow Studio/);
    assert.match(healthyHtml, /Open your profile, /);
    assert.match(healthyHtml, />Dashboard</);
    assert.match(healthyHtml, />Workspaces</);

    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ message: 'Session invalidated' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    await assert.rejects(() =>
      client.fetchQuery({ ...workspacesQueryOptions(AUTH_USER.sub), staleTime: 0 }),
    );

    const errorHtml = renderWithAppLayout(`/workspaces/${WORKSPACE_ONE.tenantId}`, client);
    assert.match(errorHtml, /Unable to load workspaces/);
    assert.match(errorHtml, /Session invalidated/);
    assert.match(errorHtml, /Logout/);
    assert.doesNotMatch(errorHtml, /Glow Studio/);
    assert.doesNotMatch(errorHtml, /Open your profile, /);
    assert.doesNotMatch(errorHtml, />Dashboard</);
    assert.doesNotMatch(errorHtml, new RegExp(`/workspaces/${WORKSPACE_ONE.tenantId}`));
  });
});

describe('business onboarding flow', () => {
  it('requires the owner details and checks their formats', () => {
    const empty = validateOnboardingForm({});
    assert.ok(!empty.valid);
    assert.deepEqual(Object.keys(empty.errors), [
      'name',
      'ownerName',
      'mobileNumber',
      'address',
      'city',
      'state',
      'pincode',
    ]);

    const filled = {
      name: '  Glow Studio  ',
      ownerName: 'Asha',
      mobileNumber: '9876543210',
      address: '1 MG Road',
      city: 'Surat',
      state: 'Gujarat',
      pincode: '395003',
    };
    assert.deepEqual(validateOnboardingForm(filled), {
      valid: true,
      payload: { ...filled, name: 'Glow Studio' },
    });

    const bad = validateOnboardingForm({ ...filled, pincode: '12', panNumber: 'nope' });
    assert.ok(!bad.valid);
    assert.deepEqual(Object.keys(bad.errors), ['pincode', 'panNumber']);

    const long = validateOnboardingForm({ ...filled, name: 'a'.repeat(MAX_BUSINESS_NAME_LENGTH + 1) });
    assert.ok(!long.valid);
  });

  it('sends POST /api/tenants with CSRF header, credentials, and exact payload only', async () => {
    let capturedUrl = '';
    let capturedInit: RequestInit | undefined;
    const createdWorkspace: WorkspaceSummary = {
      tenantId: '33333333-3333-3333-3333-333333333333',
      name: 'Spice Kitchen',
      businessType: 'TIFFIN',
      role: 'OWNER',
    };

    const previousDocument = (globalThis as unknown as { document?: unknown }).document;
    (globalThis as unknown as { document?: { cookie: string } }).document = {
      cookie: 'XSRF-TOKEN=csrf-secret-value',
    };

    globalThis.fetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
      capturedUrl = String(input);
      capturedInit = init;
      return new Response(JSON.stringify(createdWorkspace), {
        status: 201,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    try {
      const response = await createWorkspace({
        name: 'Spice Kitchen',
        ownerName: 'Asha',
        mobileNumber: '9876543210',
        address: '1 MG Road',
        city: 'Surat',
        state: 'Gujarat',
        pincode: '395003',
        ...({
          tenantId: 'ignored-client-id',
          userId: 'ignored-user-id',
          role: 'STAFF',
          status: 'INACTIVE',
        } as object),
      });

      assert.equal(capturedUrl, 'http://localhost:8080/api/tenants');
      assert.equal(capturedInit?.method, 'POST');
      assert.equal(capturedInit?.credentials, 'include');

      const headers = new Headers(capturedInit?.headers);
      assert.equal(headers.get('Content-Type'), 'application/json');
      assert.equal(headers.get('X-XSRF-TOKEN'), 'csrf-secret-value');
      assert.deepEqual(JSON.parse(String(capturedInit?.body)), {
        name: 'Spice Kitchen',
        ownerName: 'Asha',
        mobileNumber: '9876543210',
        address: '1 MG Road',
        city: 'Surat',
        state: 'Gujarat',
        pincode: '395003',
      });
      assert.deepEqual(response, createdWorkspace);
    } finally {
      (globalThis as unknown as { document?: unknown }).document = previousDocument;
    }
  });

  it('updates workspace cache, invalidates query, and navigates to backend tenantId on creation', async () => {
    const client = createQueryClientWithData([]);
    const createdWorkspace: WorkspaceSummary = {
      tenantId: '44444444-4444-4444-4444-444444444444',
      name: 'Urban Salon',
      businessType: 'SALON',
      role: 'OWNER',
    };

    const navigations: Array<{ to: string; options?: { replace?: boolean } }> = [];
    let invalidateCount = 0;
    const originalInvalidate = client.invalidateQueries.bind(client);
    client.invalidateQueries = ((...args: Parameters<typeof client.invalidateQueries>) => {
      invalidateCount += 1;
      return originalInvalidate(...args);
    }) as typeof client.invalidateQueries;

    const mutationObserver = new MutationObserver(client, {
      mutationFn: createWorkspace,
      onSuccess: (created) => {
        applyCreatedWorkspaceAndNavigate(
          client,
          AUTH_USER.sub,
          created,
          (to, options) => {
            navigations.push({ to, options });
          },
        );
      },
    });

    globalThis.fetch = (async () =>
      new Response(JSON.stringify(createdWorkspace), {
        status: 201,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    const result = await mutationObserver.mutate({ name: 'Urban Salon', ownerName: 'Asha', mobileNumber: '9876543210', address: '1 MG Road', city: 'Surat', state: 'Gujarat', pincode: '395003' });

    assert.deepEqual(result, createdWorkspace);
    assert.equal(invalidateCount, 1);
    assert.deepEqual(navigations, [
      { to: '/workspaces/44444444-4444-4444-4444-444444444444', options: { replace: true } },
    ]);

    const cached = client.getQueryData<WorkspaceListResponse>(
      workspacesQueryOptions(AUTH_USER.sub).queryKey,
    );
    assert.deepEqual(cached?.workspaces, [createdWorkspace]);

    const dashboardHtml = renderProtectedView(
      `/workspaces/${createdWorkspace.tenantId}`,
      client,
    );
    assert.match(dashboardHtml, /Urban Salon/);
    assert.match(dashboardHtml, new RegExp(createdWorkspace.tenantId));
  });

  it('prevents duplicate POST /api/tenants submissions while a creation request is in flight', async () => {
    let requestCount = 0;
    let resolveRequest: ((value: Response) => void) | undefined;

    globalThis.fetch = (() => {
      requestCount += 1;
      return new Promise<Response>((resolve) => {
        resolveRequest = resolve;
      });
    }) as typeof fetch;

    const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const observer = new MutationObserver(client, {
      mutationFn: createWorkspace,
    });

    let submittingFlag = false;
    function triggerSubmit() {
      if (submittingFlag || observer.getCurrentResult().isPending) {
        return;
      }
      submittingFlag = true;
      void observer.mutate({ name: 'First Studio', ownerName: 'Asha', mobileNumber: '9876543210', address: '1 MG Road', city: 'Surat', state: 'Gujarat', pincode: '395003' });
    }

    triggerSubmit();
    triggerSubmit();
    await Promise.resolve();
    triggerSubmit();
    assert.equal(observer.getCurrentResult().isPending, true);
    assert.equal(requestCount, 1);

    resolveRequest?.(
      new Response(
        JSON.stringify({
          tenantId: '55555555-5555-5555-5555-555555555555',
          name: 'First Studio',
          businessType: 'OTHER',
          role: 'OWNER',
        }),
        { status: 201, headers: { 'Content-Type': 'application/json' } },
      ),
    );
    await new Promise((resolve) => setTimeout(resolve, 0));
    assert.equal(requestCount, 1);
  });

  it('handles 400, 401, 403, and 5xx/network errors cleanly without unhandled rejections', async () => {
    assert.equal(
      formatCreateBusinessError({ status: 400, message: 'name: Business name must not be blank' }),
      'name: Business name must not be blank',
    );
    assert.equal(
      formatCreateBusinessError({ status: 403, message: 'User account is not active' }),
      'User account is not active',
    );
    assert.equal(
      formatCreateBusinessError({ status: 500, message: '' }),
      'Unable to create your business right now. Please try again.',
    );

    let refreshCalls = 0;
    const unauthorizedMsg = await handleCreateWorkspaceError(
      { status: 401, message: 'Unauthorized' },
      async () => {
        refreshCalls += 1;
        return null;
      },
    );
    assert.equal(refreshCalls, 1);
    assert.equal(unauthorizedMsg, 'Your session has expired. Please sign in again.');

    let unhandledCount = 0;
    const onUnhandled = () => {
      unhandledCount += 1;
    };
    process.on('unhandledRejection', onUnhandled);
    try {
      const recoveredMsg = await handleCreateWorkspaceError(
        { status: 401, message: 'Unauthorized' },
        async () => {
          throw new Error('Auth service unreachable');
        },
      );
      await new Promise((resolve) => setTimeout(resolve, 0));
      assert.equal(recoveredMsg, 'Your session has expired. Please sign in again.');
    } finally {
      process.off('unhandledRejection', onUnhandled);
    }
    assert.equal(unhandledCount, 0);

    const networkMsg = await handleCreateWorkspaceError(
      new TypeError('Failed to fetch'),
      async () => AUTH_USER,
    );
    assert.equal(networkMsg, 'Failed to fetch');
  });
});

describe('tenant settings API foundation', () => {
  it('checks canManageTenantSettings permissions for owner and employee', () => {
    assert.equal(canManageTenantSettings('OWNER'), true);
    assert.equal(canManageTenantSettings('STAFF'), false);
  });

  it('constructs tenant context, profile, and configuration requests and forwards exact payloads', async () => {
    const tenantId = WORKSPACE_ONE.tenantId;
    const calls: Array<{ url: string; method: string; credentials: RequestCredentials | undefined; xsrf: string | null; body: unknown }> = [];

    const sampleProfile: TenantProfile = {
      tenantId,
      description: 'Hair & Spa Studio',
      phone: '+1-512-555-0100',
      email: 'contact@glow.test',
      website: 'https://glow.test',
      addressLine1: '100 Main St',
      addressLine2: 'Suite 200',
      city: 'Austin',
      state: 'TX',
      postalCode: '78701',
      countryCode: 'US',
    };
    const sampleConfiguration: TenantConfiguration = {
      tenantId,
      preferredLanguage: 'en-US',
      timezone: 'America/Chicago',
    };

    const previousDocument = (globalThis as unknown as { document?: unknown }).document;
    (globalThis as unknown as { document?: { cookie: string } }).document = {
      cookie: 'XSRF-TOKEN=xsrf-token-abc',
    };

    globalThis.fetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? 'GET';
      const headers = new Headers(init?.headers);
      const parsedBody = typeof init?.body === 'string' ? JSON.parse(init.body) : null;

      calls.push({
        url,
        method,
        credentials: init?.credentials,
        xsrf: headers.get('X-XSRF-TOKEN'),
        body: parsedBody,
      });

      if (url.endsWith('/context')) {
        return new Response(JSON.stringify(WORKSPACE_ONE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith('/profile')) {
        return new Response(JSON.stringify(sampleProfile), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      return new Response(JSON.stringify(sampleConfiguration), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    try {
      const ctx = await getTenantContext(tenantId);
      assert.deepEqual(ctx, WORKSPACE_ONE);

      const profile = await getTenantProfile(tenantId);
      assert.deepEqual(profile, sampleProfile);

      const updatedProfile = await updateTenantProfile(tenantId, {
        description: 'Hair & Spa Studio',
        email: 'contact@glow.test',
        countryCode: 'US',
        ...({ tenantId: WORKSPACE_TWO.tenantId } as object),
      });
      assert.deepEqual(updatedProfile, sampleProfile);

      const config = await getTenantConfiguration(tenantId);
      assert.deepEqual(config, sampleConfiguration);

      const updatedConfig = await updateTenantConfiguration(tenantId, {
        preferredLanguage: 'en-US',
        timezone: 'America/Chicago',
        ...({ tenantId: WORKSPACE_TWO.tenantId } as object),
      });
      assert.deepEqual(updatedConfig, sampleConfiguration);

      assert.deepEqual(
        calls.map((call) => ({
          url: call.url,
          method: call.method,
          credentials: call.credentials,
          xsrf: call.xsrf,
        })),
        [
          {
            url: `http://localhost:8080/api/tenants/${tenantId}/context`,
            method: 'GET',
            credentials: 'include',
            xsrf: null,
          },
          {
            url: `http://localhost:8080/api/tenants/${tenantId}/profile`,
            method: 'GET',
            credentials: 'include',
            xsrf: null,
          },
          {
            url: `http://localhost:8080/api/tenants/${tenantId}/profile`,
            method: 'PUT',
            credentials: 'include',
            xsrf: 'xsrf-token-abc',
          },
          {
            url: `http://localhost:8080/api/tenants/${tenantId}/configuration`,
            method: 'GET',
            credentials: 'include',
            xsrf: null,
          },
          {
            url: `http://localhost:8080/api/tenants/${tenantId}/configuration`,
            method: 'PUT',
            credentials: 'include',
            xsrf: 'xsrf-token-abc',
          },
        ],
      );

      assert.deepEqual(calls[2].body, {
        description: 'Hair & Spa Studio',
        phone: null,
        email: 'contact@glow.test',
        website: null,
        addressLine1: null,
        addressLine2: null,
        city: null,
        state: null,
        postalCode: null,
        countryCode: 'US',
      });
      assert.deepEqual(calls[4].body, {
        preferredLanguage: 'en-US',
        timezone: 'America/Chicago',
      });
    } finally {
      (globalThis as unknown as { document?: unknown }).document = previousDocument;
    }
  });

  it('disables tenant queries when userSub or tenantId is missing and isolates keys across users and tenants', () => {
    const tenantA = WORKSPACE_ONE.tenantId;
    const tenantB = WORKSPACE_TWO.tenantId;

    assert.equal(tenantContextQueryOptions(null, tenantA).enabled, false);
    assert.equal(tenantContextQueryOptions(AUTH_USER.sub, null).enabled, false);
    assert.equal(tenantContextQueryOptions(AUTH_USER.sub, '').enabled, false);
    assert.equal(tenantProfileQueryOptions(undefined, tenantA).enabled, false);
    assert.equal(tenantProfileQueryOptions(AUTH_USER.sub, undefined).enabled, false);
    assert.equal(tenantConfigurationQueryOptions(null, undefined).enabled, false);

    const ctxUser1TenantA = tenantContextQueryOptions('user-1', tenantA);
    const ctxUser1TenantB = tenantContextQueryOptions('user-1', tenantB);
    const ctxUser2TenantA = tenantContextQueryOptions('user-2', tenantA);
    assert.equal(ctxUser1TenantA.enabled, true);
    assert.equal(ctxUser1TenantA.retry, shouldRetryQuery);
    assert.deepEqual(ctxUser1TenantA.queryKey, ['tenantContext', 'user-1', tenantA]);
    assert.deepEqual(ctxUser1TenantB.queryKey, ['tenantContext', 'user-1', tenantB]);
    assert.deepEqual(ctxUser2TenantA.queryKey, ['tenantContext', 'user-2', tenantA]);
    assert.notDeepEqual(ctxUser1TenantA.queryKey, ctxUser1TenantB.queryKey);
    assert.notDeepEqual(ctxUser1TenantA.queryKey, ctxUser2TenantA.queryKey);

    const profUser1TenantA = tenantProfileQueryOptions('user-1', tenantA);
    const profUser1TenantB = tenantProfileQueryOptions('user-1', tenantB);
    const profUser2TenantA = tenantProfileQueryOptions('user-2', tenantA);
    assert.equal(profUser1TenantA.enabled, true);
    assert.equal(profUser1TenantA.retry, shouldRetryQuery);
    assert.deepEqual(profUser1TenantA.queryKey, ['tenantProfile', 'user-1', tenantA]);
    assert.notDeepEqual(profUser1TenantA.queryKey, profUser1TenantB.queryKey);
    assert.notDeepEqual(profUser1TenantA.queryKey, profUser2TenantA.queryKey);

    const cfgUser1TenantA = tenantConfigurationQueryOptions('user-1', tenantA);
    const cfgUser1TenantB = tenantConfigurationQueryOptions('user-1', tenantB);
    const cfgUser2TenantA = tenantConfigurationQueryOptions('user-2', tenantA);
    assert.equal(cfgUser1TenantA.enabled, true);
    assert.equal(cfgUser1TenantA.retry, shouldRetryQuery);
    assert.deepEqual(cfgUser1TenantA.queryKey, ['tenantConfiguration', 'user-1', tenantA]);
    assert.notDeepEqual(cfgUser1TenantA.queryKey, cfgUser1TenantB.queryKey);
    assert.notDeepEqual(cfgUser1TenantA.queryKey, cfgUser2TenantA.queryKey);
  });
});

describe('staff who own no business', () => {
  function employeeClient(owned: WorkspaceSummary[]): QueryClient {
    const workspaces = owned.map((item) => ({ ...item, role: 'STAFF' as const }));
    const client = createQueryClientWithData(workspaces);
    const response: WorkspaceListResponse = { workspaces };
    client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, response);
    return client;
  }

  it('hides business creation on the workspace selector', () => {
    const html = renderWithAppLayout('/workspaces', employeeClient([WORKSPACE_ONE, WORKSPACE_TWO]));
    assert.match(html, /Select a workspace/);
    assert.doesNotMatch(html, /Create Another Business/);
  });

  it('omits the Workspaces link when there is only one business', () => {
    const html = renderWithAppLayout(
      `/workspaces/${WORKSPACE_ONE.tenantId}`,
      employeeClient([WORKSPACE_ONE]),
    );
    assert.doesNotMatch(html, /href="\/workspaces"/);
    // The link lives on the profile page, not in the sidebar.
    assert.doesNotMatch(html, /Start your own business/);
  });
});

describe('unreleased screens', () => {
  it('leaves them out of the owner menu while their flags are off', () => {
    featureFlags.operatingSchedule = false;
    featureFlags.capabilities = false;
    try {
      const html = renderWithAppLayout(
        `/workspaces/${WORKSPACE_ONE.tenantId}`,
        createQueryClientWithData([{ ...WORKSPACE_ONE, role: 'OWNER' }]),
      );
      assert.match(html, />Setup</);
      assert.doesNotMatch(html, /Operating Schedule|Capabilities/);
    } finally {
      featureFlags.operatingSchedule = true;
      featureFlags.capabilities = true;
    }
  });
});

describe('setup section', () => {
  it('gives each person only the tabs they may use', () => {
    const labels = (workspace: WorkspaceSummary) => setupTabs(workspace).map((tab) => tab.label);
    const staff: WorkspaceSummary = { ...WORKSPACE_ONE, role: 'STAFF', permissions: [] };

    assert.deepEqual(labels({ ...WORKSPACE_ONE, role: 'OWNER' }).slice(0, 2), [
      'Business Settings',
      'Roles',
    ]);
    assert.deepEqual(labels(staff), []);
    assert.deepEqual(labels({ ...staff, permissions: ['TRAINING_MANAGE'] }), ['Academy']);
  });
});

describe('onboarding gate for invited employees', () => {  function renderGate(workspaces: WorkspaceSummary[]): string {
    const client = createQueryClientWithData(workspaces);
    client.setQueryData(pendingInvitationsQueryOptions(AUTH_USER.sub).queryKey, [
      { invitationId: 'invite-1', tenantName: 'Glow Studio' },
    ]);
    return renderToStaticMarkup(
      <QueryClientProvider client={client}>
        <AuthContext.Provider value={createAuthValue()}>
          <MemoryRouter initialEntries={['/workspaces']}>
            <Routes>
              <Route element={<OnboardingGate />}>
                <Route path="/workspaces" element={<p>dashboard content</p>} />
              </Route>
            </Routes>
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );
  }

  it('shows only onboarding until the employee has joined', () => {
    const html = renderGate([]);
    assert.match(html, /Glow Studio/);
    assert.match(html, /Continue/);
    assert.doesNotMatch(html, /dashboard content|Primary navigation/);
  });

  it('lets a member of a business through', () => {
    assert.match(renderGate([WORKSPACE_ONE]), /dashboard content/);
  });
});

describe('subscription gate', () => {
  function renderGate(
    response: WorkspaceListResponse,
    path = '/workspaces',
    onboarding?: OnboardingStatus,
  ): string {
    const client = createQueryClientWithData([]);
    if (onboarding) {
      client.setQueryData(
        onboardingStatusQueryOptions(AUTH_USER.sub, WORKSPACE_ONE.tenantId).queryKey,
        onboarding,
      );
    }
    client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, response);
    client.setQueryData(pendingInvitationsQueryOptions(AUTH_USER.sub).queryKey, []);
    return renderToStaticMarkup(
      <QueryClientProvider client={client}>
        <AuthContext.Provider value={createAuthValue()}>
          <MemoryRouter initialEntries={[path]}>
            <Routes>
              <Route element={<OnboardingGate />}>
                <Route path="*" element={<p>app content</p>} />
              </Route>
            </Routes>
          </MemoryRouter>
        </AuthContext.Provider>
      </QueryClientProvider>,
    );
  }

  it('asks a new owner to pay or enter a code before anything else', () => {
    const html = renderGate({
      workspaces: [],
      hasUnusedSubscription: false,
    });
    assert.match(html, /Referral code/);
    assert.match(html, /₹3,000/);
    assert.match(html, /₹16,000/);
    assert.match(html, /₹29,000/);
    assert.equal(html.match(/disabled=""[^>]*>Pay ₹/g)?.length, 3);
    assert.match(html, /Signed in as/);
    assert.doesNotMatch(html, /app content/);
  });

  it('shows owners the access page and employees the renewal message', () => {
    const blocked = (role: WorkspaceSummary['role']) =>
      renderGate({
        workspaces: [{ ...WORKSPACE_ONE, role }],
        inactiveTenantIds: [WORKSPACE_ONE.tenantId],
      });
    assert.match(blocked('OWNER'), /Referral code/);
    assert.match(blocked('STAFF'), /Ask your owner to renew/);
    assert.doesNotMatch(blocked('STAFF'), /Referral code|app content/);
  });

  it('keeps a new employee on the joining steps until they are done', () => {
    const render = (onboarding: OnboardingStatus) =>
      renderGate(
        {
          workspaces: [{ ...WORKSPACE_ONE, role: 'STAFF' }],
          pendingOnboardingTenantIds: [WORKSPACE_ONE.tenantId],
        },
        `/workspaces/${WORKSPACE_ONE.tenantId}/customers`,
        onboarding,
      );
    const nda = { versionId: 'v1', version: 1, fileName: 'nda.pdf', signed: false };

    const details = render({ detailsDone: false, aadhaarDone: false, nda });
    for (const label of ['Name', 'Surname', 'Block', 'City', 'State', 'Pincode', 'Phone number']) {
      assert.match(details, new RegExp(`>${label}</label>`));
    }
    assert.match(details, /Step 1 of 3/);
    assert.match(render({ detailsDone: true, aadhaarDone: false, nda: null }), /Step 2 of 2/);
    const signing = render({ detailsDone: true, aadhaarDone: true, nda });
    assert.match(signing, /Read the NDA/);
    assert.match(signing, /api\/tenants\/[^"]+\/nda\/file/);
    for (const html of [details, signing]) {
      assert.doesNotMatch(html, /app content/);
    }
  });

  it('leaves active businesses open when another one is not active', () => {
    const response: WorkspaceListResponse = {
      workspaces: [WORKSPACE_ONE, WORKSPACE_TWO],
      inactiveTenantIds: [WORKSPACE_TWO.tenantId],
    };
    assert.match(renderGate(response, `/workspaces/${WORKSPACE_ONE.tenantId}`), /app content/);
    assert.doesNotMatch(
      renderGate(response, `/workspaces/${WORKSPACE_TWO.tenantId}/customers`),
      /app content/,
    );
  });
});

