import assert from 'node:assert/strict';
import { afterEach, describe, it } from 'node:test';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import {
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
import { getWorkspaces } from '@/services/workspace-service';
import type { ApiError } from '@/types/common';
import type { WorkspaceListResponse, WorkspaceSummary } from '@/types/workspace';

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
  role: 'MANAGER',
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
    refreshUser: async () => undefined,
    ...overrides,
  };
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
    assert.equal(formatTenantRole('STAFF'), 'Staff');
  });

  it('refreshes auth user before refetching when error status is 401', async () => {
    const calls: string[] = [];
    await retryWorkspaceQuery(
      { status: 401, message: 'Unauthorized' },
      async () => {
        calls.push('refetch');
      },
      async () => {
        calls.push('refreshUser');
      },
    );
    assert.deepEqual(calls, ['refreshUser', 'refetch']);

    calls.length = 0;
    await retryWorkspaceQuery(
      { status: 500, message: 'Server error' },
      async () => {
        calls.push('refetch');
      },
      async () => {
        calls.push('refreshUser');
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
      defaultOptions: { queries: { retry: false, retryOnMount: false } },
    });
    await assert.rejects(() => errorClient.fetchQuery(workspacesQueryOptions(AUTH_USER.sub)));

    const pageHtml = renderProtectedView('/', errorClient);
    assert.match(pageHtml, /Unable to load workspaces/);
    assert.match(pageHtml, /Database unavailable/);
    assert.match(pageHtml, /Retry/);
  });

  it('renders placeholder onboarding screen when workspace list is empty', () => {
    const client = createQueryClientWithData([]);
    const html = renderProtectedView('/onboarding', client);

    assert.match(html, /Create your first business/);
    assert.match(html, /Business creation setup is coming next/);
    assert.match(html, /Check again/);
  });

  it('renders workspace selection screen with explicit tenantId links for multiple workspaces', () => {
    const client = createQueryClientWithData([WORKSPACE_ONE, WORKSPACE_TWO]);
    const html = renderProtectedView('/workspaces', client);

    assert.match(html, /Select a workspace/);
    assert.match(html, /Glow Studio/);
    assert.match(html, /Daily Dabba/);
    assert.match(html, new RegExp(`/workspaces/${WORKSPACE_ONE.tenantId}`));
    assert.match(html, new RegExp(`/workspaces/${WORKSPACE_TWO.tenantId}`));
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
});
