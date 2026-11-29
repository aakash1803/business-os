import assert from 'node:assert/strict';
import { afterEach, describe, it } from 'node:test';
import { MutationObserver, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import { BusinessSettingsPage } from '@/features/settings/BusinessSettingsPage';
import {
  buildUpdateTenantProfilePayload,
  handleSettingsMutationError,
  PROFILE_FIELD_LIMITS,
  syncConfigurationCache,
  syncProfileCache,
  toConfigurationFormValues,
  toProfileFormValues,
  validateConfigurationForm,
  validateProfileForm,
} from '@/features/settings/settings-form';
import {
  tenantConfigurationQueryOptions,
  tenantContextQueryOptions,
  tenantProfileQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { updateTenantConfiguration, updateTenantProfile } from '@/services/workspace-service';
import type {
  TenantConfiguration,
  TenantContext,
  TenantProfile,
  TenantRole,
  WorkspaceListResponse,
} from '@/types/workspace';

const AUTH_USER = {
  sub: 'cognito-settings-user',
  email: 'owner@businessos.io',
  name: 'Owner User',
  username: 'owner',
  emailVerified: true,
};

const TENANT_ID = '11111111-1111-1111-1111-111111111111';
const SECOND_TENANT_ID = '22222222-2222-2222-2222-222222222222';

const SAMPLE_PROFILE: TenantProfile = {
  tenantId: TENANT_ID,
  description: 'Neighborhood salon & spa',
  phone: '+1-512-555-0199',
  email: 'hello@glowstudio.com',
  website: 'https://glowstudio.com',
  addressLine1: '101 Congress Ave',
  addressLine2: 'Suite 300',
  city: 'Austin',
  state: 'TX',
  postalCode: '78701',
  countryCode: 'US',
};

const SAMPLE_CONFIG: TenantConfiguration = {
  tenantId: TENANT_ID,
  preferredLanguage: 'en-US',
  timezone: 'America/Chicago',
};

const originalFetch = globalThis.fetch;

afterEach(() => {
  globalThis.fetch = originalFetch;
});

function makeContext(role: TenantRole): TenantContext {
  return {
    tenantId: TENANT_ID,
    name: 'Glow Studio',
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

function seedSettingsQueries(
  client: QueryClient,
  options: {
    context?: TenantContext;
    profile?: TenantProfile;
    configuration?: TenantConfiguration;
    workspaces?: TenantContext[];
  },
) {
  if (options.workspaces !== undefined) {
    client.setQueryData<WorkspaceListResponse>(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
      workspaces: options.workspaces,
    });
  }
  if (options.context !== undefined) {
    client.setQueryData(
      tenantContextQueryOptions(AUTH_USER.sub, TENANT_ID).queryKey,
      options.context,
    );
  }
  if (options.profile !== undefined) {
    client.setQueryData(
      tenantProfileQueryOptions(AUTH_USER.sub, TENANT_ID).queryKey,
      options.profile,
    );
  }
  if (options.configuration !== undefined) {
    client.setQueryData(
      tenantConfigurationQueryOptions(AUTH_USER.sub, TENANT_ID).queryKey,
      options.configuration,
    );
  }
}

function renderSettingsWithLayout(
  client: QueryClient,
  initialEntry = `/workspaces/${TENANT_ID}/settings`,
): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={createAuthValue()}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<AppLayout />}>
              <Route path="/workspaces/:tenantId/settings" element={<BusinessSettingsPage />} />
            </Route>
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

describe('M6 Business Settings route, navigation, loading, and permissions', () => {
  it('renders Business Settings navigation link for all active tenant roles while preserving workspace nav', () => {
    const roles: TenantRole[] = ['OWNER', 'ADMIN', 'MANAGER', 'STAFF'];

    for (const role of roles) {
      const client = createSettledClient();
      const context = makeContext(role);
      seedSettingsQueries(client, {
        workspaces: [
          context,
          { tenantId: SECOND_TENANT_ID, name: 'Daily Dabba', businessType: 'TIFFIN', role: 'OWNER' },
        ],
        context,
        profile: SAMPLE_PROFILE,
        configuration: SAMPLE_CONFIG,
      });

      const html = renderSettingsWithLayout(client);
      assert.match(html, new RegExp(`href="/workspaces/${TENANT_ID}"`));
      assert.match(html, new RegExp(`href="/workspaces/${TENANT_ID}/settings"[^>]*>.*Business Settings`));
      assert.match(html, /href="\/workspaces"/);
    }
  });

  it('renders context loading state, 403/404 unavailable state, and transient context error state', async () => {
    const pendingClient = createSettledClient();
    const pendingHtml = renderSettingsWithLayout(pendingClient);
    assert.match(pendingHtml, /Loading business settings\.\.\./);
    assert.doesNotMatch(pendingHtml, /Business Profile/);

    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ detail: 'User does not have active membership in this tenant' }), {
        status: 403,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    const forbiddenClient = createSettledClient();
    await assert.rejects(() =>
      forbiddenClient.fetchQuery({
        ...tenantContextQueryOptions(AUTH_USER.sub, TENANT_ID),
        retry: false,
      }),
    );
    const forbiddenHtml = renderSettingsWithLayout(forbiddenClient);
    assert.match(forbiddenHtml, /Workspace unavailable/);
    assert.match(forbiddenHtml, /Back to workspaces/);

    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ message: 'Upstream timeout' }), {
        status: 503,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    const serverErrClient = createSettledClient();
    await assert.rejects(() =>
      serverErrClient.fetchQuery({
        ...tenantContextQueryOptions(AUTH_USER.sub, TENANT_ID),
        retry: false,
      }),
    );
    const serverErrHtml = renderSettingsWithLayout(serverErrClient);
    assert.match(serverErrHtml, /Unable to load business settings/);
    assert.match(serverErrHtml, /Retry/);
  });

  it('handles loading and error states independently between profile and preferences sections', async () => {
    const client = createSettledClient();
    const context = makeContext('OWNER');
    seedSettingsQueries(client, {
      workspaces: [context],
      context,
      configuration: SAMPLE_CONFIG,
    });

    // Profile pending while preferences already hydrated
    const pendingProfileHtml = renderSettingsWithLayout(client);
    assert.match(pendingProfileHtml, /Loading business profile\.\.\./);
    assert.match(pendingProfileHtml, /value="America\/Chicago"/);

    // Profile errored while preferences stay healthy
    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ detail: 'Profile store offline' }), {
        status: 503,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    await assert.rejects(() =>
      client.fetchQuery({
        ...tenantProfileQueryOptions(AUTH_USER.sub, TENANT_ID),
        retry: false,
      }),
    );
    const partialErrorHtml = renderSettingsWithLayout(client);
    assert.match(partialErrorHtml, /Profile store offline/);
    assert.match(partialErrorHtml, /Retry profile/);
    assert.match(partialErrorHtml, /value="America\/Chicago"/);
    assert.match(partialErrorHtml, /Save preferences/);
  });

  it('uses authoritative tenantContext role for editability (OWNER/ADMIN editable, MANAGER/STAFF read-only)', () => {
    // Workspace list stale as STAFF, but authoritative tenantContext says ADMIN -> editable
    const adminClient = createSettledClient();
    seedSettingsQueries(adminClient, {
      workspaces: [makeContext('STAFF')],
      context: makeContext('ADMIN'),
      profile: SAMPLE_PROFILE,
      configuration: SAMPLE_CONFIG,
    });
    const adminHtml = renderSettingsWithLayout(adminClient);
    assert.match(adminHtml, /Save profile/);
    assert.match(adminHtml, /Save preferences/);
    assert.doesNotMatch(adminHtml, /Read-only access/);
    assert.doesNotMatch(adminHtml, /<input[^>]*name="email"[^>]*readonly/);

    // Workspace list stale as OWNER, but authoritative tenantContext says MANAGER -> read-only without Save buttons
    const managerClient = createSettledClient();
    seedSettingsQueries(managerClient, {
      workspaces: [makeContext('OWNER')],
      context: makeContext('MANAGER'),
      profile: SAMPLE_PROFILE,
      configuration: SAMPLE_CONFIG,
    });
    const managerHtml = renderSettingsWithLayout(managerClient);
    assert.match(managerHtml, /Read-only access/);
    assert.match(managerHtml, /<textarea[^>]*name="description"[^>]*readonly/);
    assert.match(managerHtml, /<input[^>]*name="email"[^>]*readonly/);
    assert.match(managerHtml, /<input[^>]*name="preferredLanguage"[^>]*readonly/);
    assert.doesNotMatch(managerHtml, /Save profile/);
    assert.doesNotMatch(managerHtml, /Save preferences/);

    // STAFF -> read-only without Save buttons
    const staffClient = createSettledClient();
    seedSettingsQueries(staffClient, {
      workspaces: [makeContext('STAFF')],
      context: makeContext('STAFF'),
      profile: SAMPLE_PROFILE,
      configuration: SAMPLE_CONFIG,
    });
    const staffHtml = renderSettingsWithLayout(staffClient);
    assert.match(staffHtml, /Read-only access/);
    assert.doesNotMatch(staffHtml, /Save profile/);
    assert.doesNotMatch(staffHtml, /Save preferences/);
  });

  it('hydrates all 10 profile fields and both preference fields cleanly from GET data', () => {
    const client = createSettledClient();
    const context = makeContext('OWNER');
    seedSettingsQueries(client, {
      workspaces: [context],
      context,
      profile: SAMPLE_PROFILE,
      configuration: SAMPLE_CONFIG,
    });

    const html = renderSettingsWithLayout(client);
    assert.match(html, /Neighborhood salon &amp; spa/);
    assert.match(html, /value="\+1-512-555-0199"/);
    assert.match(html, /value="hello@glowstudio\.com"/);
    assert.match(html, /value="https:\/\/glowstudio\.com"/);
    assert.match(html, /value="101 Congress Ave"/);
    assert.match(html, /value="Suite 300"/);
    assert.match(html, /value="Austin"/);
    assert.match(html, /value="TX"/);
    assert.match(html, /value="78701"/);
    assert.match(html, /value="US"/);
    assert.match(html, /value="en-US"/);
    assert.match(html, /value="America\/Chicago"/);
  });
});

describe('M6 Business Settings validation, payloads, cache sync, and duplicate prevention', () => {
  it('builds full-replacement profile payload with all 10 keys and cleared fields sent as null', () => {
    const formValues = toProfileFormValues({
      ...SAMPLE_PROFILE,
      phone: null,
      addressLine2: null,
    });
    assert.equal(formValues.phone, '');
    assert.equal(formValues.addressLine2, '');

    formValues.email = '   ';
    formValues.countryCode = 'in';

    const validation = validateProfileForm(formValues);
    assert.equal(validation.valid, true);
    if (!validation.valid) {
      throw new Error('Expected valid profile');
    }

    assert.deepEqual(validation.payload, {
      description: 'Neighborhood salon & spa',
      phone: null,
      email: null,
      website: 'https://glowstudio.com',
      addressLine1: '101 Congress Ave',
      addressLine2: null,
      city: 'Austin',
      state: 'TX',
      postalCode: '78701',
      countryCode: 'IN',
    });

    const invalid = validateProfileForm({
      ...buildUpdateTenantProfilePayload(formValues),
      description: 'x'.repeat(PROFILE_FIELD_LIMITS.description + 1),
      phone: '',
      email: 'not-an-email',
      website: 'javascript:alert(1)',
      addressLine1: '',
      addressLine2: '',
      city: '',
      state: '',
      postalCode: '',
      countryCode: 'USA',
    });
    assert.equal(invalid.valid, false);
    if (invalid.valid) {
      throw new Error('Expected invalid profile');
    }
    assert.ok(invalid.errors.description);
    assert.ok(invalid.errors.email);
    assert.ok(invalid.errors.website);
    assert.ok(invalid.errors.countryCode);
  });

  it('validates configuration payload and requires both preferredLanguage and timezone', () => {
    const initial = toConfigurationFormValues(SAMPLE_CONFIG);
    assert.deepEqual(initial, { preferredLanguage: 'en-US', timezone: 'America/Chicago' });

    const validUtc = validateConfigurationForm({ preferredLanguage: ' en ', timezone: ' UTC ' });
    assert.deepEqual(validUtc, {
      valid: true,
      payload: { preferredLanguage: 'en', timezone: 'UTC' },
    });

    const invalid = validateConfigurationForm({ preferredLanguage: '123', timezone: 'Mars/Olympus' });
    assert.equal(invalid.valid, false);
    if (invalid.valid) {
      throw new Error('Expected invalid configuration');
    }
    assert.ok(invalid.errors.preferredLanguage);
    assert.ok(invalid.errors.timezone);

    const blank = validateConfigurationForm({ preferredLanguage: '  ', timezone: '  ' });
    assert.equal(blank.valid, false);
    if (blank.valid) {
      throw new Error('Expected blank configuration error');
    }
    assert.equal(blank.errors.preferredLanguage, 'Preferred language is required.');
    assert.equal(blank.errors.timezone, 'Timezone is required.');
  });

  it('synchronizes query caches after successful profile and configuration saves', async () => {
    const client = createSettledClient();
    const context = makeContext('OWNER');
    seedSettingsQueries(client, {
      workspaces: [context],
      context,
      profile: SAMPLE_PROFILE,
      configuration: SAMPLE_CONFIG,
    });

    const updatedProfileResponse: TenantProfile = {
      ...SAMPLE_PROFILE,
      description: 'Updated Studio Description',
      phone: null,
      countryCode: 'CA',
    };
    const updatedConfigResponse: TenantConfiguration = {
      tenantId: TENANT_ID,
      preferredLanguage: 'fr-CA',
      timezone: 'America/Toronto',
    };

    const requests: Array<{ url: string; method: string; body: unknown }> = [];
    globalThis.fetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const body = typeof init?.body === 'string' ? JSON.parse(init.body) : null;
      requests.push({ url, method: init?.method ?? 'GET', body });

      if (url.endsWith('/profile')) {
        return new Response(JSON.stringify(updatedProfileResponse), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      return new Response(JSON.stringify(updatedConfigResponse), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const profileObserver = new MutationObserver(client, {
      mutationFn: (payload: ReturnType<typeof buildUpdateTenantProfilePayload>) =>
        updateTenantProfile(TENANT_ID, payload),
      onSuccess: (saved) => syncProfileCache(client, AUTH_USER.sub, TENANT_ID, saved),
    });

    const configObserver = new MutationObserver(client, {
      mutationFn: (payload: { preferredLanguage: string; timezone: string }) =>
        updateTenantConfiguration(TENANT_ID, payload),
      onSuccess: (saved) => syncConfigurationCache(client, AUTH_USER.sub, TENANT_ID, saved),
    });

    await profileObserver.mutate({
      ...buildUpdateTenantProfilePayload(toProfileFormValues(updatedProfileResponse)),
    });
    await configObserver.mutate({ preferredLanguage: 'fr-CA', timezone: 'America/Toronto' });

    assert.equal(requests[0].method, 'PUT');
    assert.equal(requests[0].url, `http://localhost:8080/api/tenants/${TENANT_ID}/profile`);
    assert.deepEqual(requests[0].body, {
      description: 'Updated Studio Description',
      phone: null,
      email: 'hello@glowstudio.com',
      website: 'https://glowstudio.com',
      addressLine1: '101 Congress Ave',
      addressLine2: 'Suite 300',
      city: 'Austin',
      state: 'TX',
      postalCode: '78701',
      countryCode: 'CA',
    });

    assert.equal(requests[1].method, 'PUT');
    assert.equal(requests[1].url, `http://localhost:8080/api/tenants/${TENANT_ID}/configuration`);
    assert.deepEqual(requests[1].body, {
      preferredLanguage: 'fr-CA',
      timezone: 'America/Toronto',
    });

    const renderedAfterSave = renderSettingsWithLayout(client);
    assert.match(renderedAfterSave, /Updated Studio Description/);
    assert.match(renderedAfterSave, /value="CA"/);
    assert.match(renderedAfterSave, /value="fr-CA"/);
    assert.match(renderedAfterSave, /value="America\/Toronto"/);
  });

  it('prevents duplicate PUT submissions while in flight and handles failed saves cleanly', async () => {
    let requestCount = 0;
    let resolvePut: ((response: Response) => void) | undefined;

    globalThis.fetch = (() => {
      requestCount += 1;
      return new Promise<Response>((resolve) => {
        resolvePut = resolve;
      });
    }) as typeof fetch;

    const client = createSettledClient();
    const observer = new MutationObserver(client, {
      mutationFn: (payload: { preferredLanguage: string; timezone: string }) =>
        updateTenantConfiguration(TENANT_ID, payload),
    });

    let submitting = false;
    let pendingMutation: Promise<unknown> | undefined;
    function triggerSave() {
      if (submitting || observer.getCurrentResult().isPending) {
        return;
      }
      submitting = true;
      pendingMutation = observer.mutate({ preferredLanguage: 'en', timezone: 'UTC' });
    }

    triggerSave();
    triggerSave();
    await Promise.resolve();
    triggerSave();
    assert.equal(requestCount, 1);

    resolvePut?.(
      new Response(JSON.stringify({ detail: 'Insufficient tenant role permissions for this operation' }), {
        status: 403,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    await assert.rejects(
      () => pendingMutation!,
      (err: unknown) =>
        typeof err === 'object' &&
        err !== null &&
        (err as { status?: unknown }).status === 403,
    );

    const invalidatedKeys: unknown[] = [];
    const originalInvalidate = client.invalidateQueries.bind(client);
    client.invalidateQueries = ((...args: Parameters<typeof client.invalidateQueries>) => {
      if (args[0]?.queryKey) {
        invalidatedKeys.push(args[0].queryKey);
      }
      return originalInvalidate(...args);
    }) as typeof client.invalidateQueries;

    let refreshCalls = 0;
    const msg403 = await handleSettingsMutationError(
      { status: 403, message: 'Insufficient tenant role permissions for this operation' },
      client,
      AUTH_USER.sub,
      TENANT_ID,
      async () => {
        refreshCalls += 1;
        return AUTH_USER;
      },
      'Fallback',
    );
    assert.equal(msg403, 'Insufficient tenant role permissions for this operation');
    assert.equal(refreshCalls, 0);
    assert.deepEqual(invalidatedKeys, [
      ['tenantContext', AUTH_USER.sub, TENANT_ID],
      ['workspaces', AUTH_USER.sub],
    ]);

    const msg401 = await handleSettingsMutationError(
      { status: 401, message: 'Unauthorized' },
      client,
      AUTH_USER.sub,
      TENANT_ID,
      async () => {
        refreshCalls += 1;
        throw new Error('Auth offline');
      },
      'Fallback',
    );
    assert.equal(refreshCalls, 1);
    assert.equal(msg401, 'Your session has expired. Please sign in again.');
  });
});
