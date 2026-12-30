import { featureFlags } from '@/lib/features';
import assert from 'node:assert/strict';
import { afterEach, describe, it } from 'node:test';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import {
  formatCataloguePrice,
  getCurrencyFractionDigits,
  getPriceInputPlaceholder,
  getPriceInputStep,
  SUPPORTED_CURRENCY_OPTIONS,
} from '@/features/catalogue/catalogue-currency';
import {
  canManageCapabilities,
  canManageCatalogue,
  handleCatalogueMutationError,
  toCatalogueItemFormValues,
  validateCatalogueItemForm,
  validateCategoryForm,
} from '@/features/catalogue/catalogue-form';
import {
  catalogueCategoriesQueryOptions,
  catalogueItemDetailQueryOptions,
  catalogueItemsQueryOptions,
  catalogueKeys,
  invalidateTenantCapabilities,
  syncCatalogueItemAfterSave,
  tenantCapabilitiesQueryOptions,
} from '@/features/catalogue/catalogue-query';
import { CapabilitiesPage } from '@/features/catalogue/CapabilitiesPage';
import { CatalogueItemCreatePage } from '@/features/catalogue/CatalogueItemCreatePage';
import { CatalogueItemDetailPage } from '@/features/catalogue/CatalogueItemDetailPage';
import { CatalogueItemForm } from '@/features/catalogue/CatalogueItemForm';
import { CataloguePage } from '@/features/catalogue/CataloguePage';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import {
  createCatalogueCategory,
  createCatalogueItem,
  listCatalogueCategories,
  listCatalogueItems,
  listTenantCapabilities,
  updateCatalogueItemAvailability,
  updateTenantCapability,
} from '@/services/catalogue-service';
import type {
  CatalogueCategory,
  CatalogueItem,
  TenantCapability,
} from '@/types/catalogue';
import type { PageResponse } from '@/types/common';
import type { TenantContext, TenantRole, WorkspaceListResponse } from '@/types/workspace';

// These tests cover the screens as released.
featureFlags.operatingSchedule = true;
featureFlags.capabilities = true;

const AUTH_USER = {
  sub: 'cognito-catalogue-user',
  email: 'owner@businessos.io',
  name: 'Owner User',
  username: 'owner',
  emailVerified: true,
};

const TENANT_A = '11111111-1111-1111-1111-111111111111';
const TENANT_B = '22222222-2222-2222-2222-222222222222';
const CAT_HAIR = 'cccccccc-cccc-cccc-cccc-ccccccccccc1';
const CAT_PRODUCTS = 'cccccccc-cccc-cccc-cccc-ccccccccccc2';
const ITEM_PRODUCT = 'dddddddd-dddd-dddd-dddd-ddddddddddd1';
const ITEM_SERVICE = 'dddddddd-dddd-dddd-dddd-ddddddddddd2';
const ITEM_QUOTE = 'dddddddd-dddd-dddd-dddd-ddddddddddd3';

const CAPABILITIES_ENABLED: TenantCapability[] = [
  {
    capability: 'CATALOGUE',
    label: 'Catalogue (Products & Services)',
    description: 'Manage products, services, categories, and pricing.',
    enabled: true,
    updatedAt: '2026-11-30T10:00:00Z',
  },
];

const CAPABILITIES_DISABLED: TenantCapability[] = [
  {
    capability: 'CATALOGUE',
    label: 'Catalogue (Products & Services)',
    description: 'Manage products, services, categories, and pricing.',
    enabled: false,
    updatedAt: null,
  },
];

const SAMPLE_CATEGORIES: CatalogueCategory[] = [
  {
    id: CAT_HAIR,
    tenantId: TENANT_A,
    name: 'Hair Styling',
    description: 'Salon haircuts and styling treatments',
    status: 'ACTIVE',
    createdAt: '2026-11-30T09:00:00Z',
    updatedAt: '2026-11-30T09:00:00Z',
  },
  {
    id: CAT_PRODUCTS,
    tenantId: TENANT_A,
    name: 'Retail Shelf',
    description: null,
    status: 'INACTIVE',
    createdAt: '2026-11-30T09:10:00Z',
    updatedAt: '2026-11-30T09:10:00Z',
  },
];

const SAMPLE_ITEMS: CatalogueItem[] = [
  {
    id: ITEM_PRODUCT,
    tenantId: TENANT_A,
    categoryId: CAT_PRODUCTS,
    itemType: 'PRODUCT',
    name: 'Argan Hair Serum',
    description: 'Lightweight finishing oil',
    sku: 'SKU-ARGAN-01',
    priceAmount: 500,
    currencyCode: 'JPY',
    unitLabel: 'bottle',
    durationMinutes: null,
    available: true,
    status: 'ACTIVE',
    createdAt: '2026-11-30T09:30:00Z',
    updatedAt: '2026-11-30T09:30:00Z',
  },
  {
    id: ITEM_SERVICE,
    tenantId: TENANT_A,
    categoryId: CAT_HAIR,
    itemType: 'SERVICE',
    name: 'Express Blowout',
    description: 'Wash and blow-dry session',
    sku: null,
    priceAmount: 1.255,
    currencyCode: 'KWD',
    unitLabel: 'session',
    durationMinutes: 45,
    available: true,
    status: 'ACTIVE',
    createdAt: '2026-11-30T09:40:00Z',
    updatedAt: '2026-11-30T09:40:00Z',
  },
  {
    id: ITEM_QUOTE,
    tenantId: TENANT_A,
    categoryId: null,
    itemType: 'SERVICE',
    name: 'Bridal Consultation',
    description: 'Custom styling package quoted on request',
    sku: null,
    priceAmount: null,
    currencyCode: null,
    unitLabel: null,
    durationMinutes: 90,
    available: false,
    status: 'INACTIVE',
    createdAt: '2026-11-30T09:50:00Z',
    updatedAt: '2026-11-30T09:50:00Z',
  },
];

const SAMPLE_PAGE: PageResponse<CatalogueItem> = {
  content: SAMPLE_ITEMS,
  page: 0,
  size: 10,
  totalElements: 15,
  totalPages: 2,
  first: true,
  last: false,
  numberOfElements: SAMPLE_ITEMS.length,
  empty: false,
};

function createAuthValue(overrides: Partial<AuthContextValue> = {}): AuthContextValue {
  return {
    user: AUTH_USER,
    isAuthenticated: true,
    isLoading: false,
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
        staleTime: Infinity,
      },
    },
  });
}

function buildTenantContext(role: TenantRole, tenantId = TENANT_A): TenantContext {
  return {
    tenantId,
    name: tenantId === TENANT_A ? 'Glow Salon' : 'Tiffin Express',
    businessType: tenantId === TENANT_A ? 'SALON' : 'TIFFIN',
    role,
  };
}

function seedWorkspaceClient(
  role: TenantRole,
  capabilities: TenantCapability[],
  tenantId = TENANT_A,
  permissions: TenantContext['permissions'] = [],
): QueryClient {
  const client = createSettledClient();
  const context = { ...buildTenantContext(role, tenantId), permissions };
  const listResponse: WorkspaceListResponse = { workspaces: [context] };
  client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, listResponse);
  client.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, tenantId).queryKey, context);
  client.setQueryData(
    tenantCapabilitiesQueryOptions(AUTH_USER.sub, tenantId).queryKey,
    capabilities,
  );
  return client;
}

function renderWithLayout(
  client: QueryClient,
  initialPath: string,
  authValue = createAuthValue(),
): string {
  return renderToStaticMarkup(
    <AuthContext.Provider value={authValue}>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[initialPath]}>
          <Routes>
            <Route element={<AppLayout />}>
              <Route path="/workspaces/:tenantId/capabilities" element={<CapabilitiesPage />} />
              <Route path="/workspaces/:tenantId/catalogue" element={<CataloguePage />} />
              <Route
                path="/workspaces/:tenantId/catalogue/new"
                element={<CatalogueItemCreatePage />}
              />
              <Route
                path="/workspaces/:tenantId/catalogue/:itemId"
                element={<CatalogueItemDetailPage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </AuthContext.Provider>,
  );
}

const originalFetch = globalThis.fetch;
const originalDocument = (globalThis as { document?: unknown }).document;

afterEach(() => {
  globalThis.fetch = originalFetch;
  if (originalDocument === undefined) {
    delete (globalThis as { document?: unknown }).document;
  } else {
    (globalThis as { document?: unknown }).document = originalDocument;
  }
});

describe('M10 Phase 5: Business Capabilities and Catalogue', () => {
  it('supports ISO-4217 currency precision rules for 0, 2, and 3 minor units without hardcoded defaults', () => {
    assert.equal(toCatalogueItemFormValues().currencyCode, '');
    assert.ok(SUPPORTED_CURRENCY_OPTIONS.some((opt) => opt.code === 'INR' && opt.fractionDigits === 2));
    assert.ok(SUPPORTED_CURRENCY_OPTIONS.some((opt) => opt.code === 'USD' && opt.fractionDigits === 2));
    assert.ok(SUPPORTED_CURRENCY_OPTIONS.some((opt) => opt.code === 'JPY' && opt.fractionDigits === 0));
    assert.ok(SUPPORTED_CURRENCY_OPTIONS.some((opt) => opt.code === 'KWD' && opt.fractionDigits === 3));

    assert.equal(getCurrencyFractionDigits('jpy'), 0);
    assert.equal(getCurrencyFractionDigits('INR'), 2);
    assert.equal(getCurrencyFractionDigits('KWD'), 3);
    assert.equal(getCurrencyFractionDigits('CLF'), null);
    assert.equal(getCurrencyFractionDigits('XAU'), null);
    assert.equal(getCurrencyFractionDigits('XYZ'), null);

    assert.equal(getPriceInputStep('JPY'), '1');
    assert.equal(getPriceInputStep('USD'), '0.01');
    assert.equal(getPriceInputStep('KWD'), '0.001');
    assert.equal(getPriceInputPlaceholder('JPY'), '500');
    assert.equal(getPriceInputPlaceholder('KWD'), '1.255');

    assert.equal(formatCataloguePrice(500, 'JPY', 'bottle'), 'JPY 500 / bottle');
    assert.equal(formatCataloguePrice(180.5, 'INR', null), 'INR 180.50');
    assert.equal(formatCataloguePrice(1.255, 'KWD', 'session'), 'KWD 1.255 / session');
    assert.equal(formatCataloguePrice(null, null, null), 'Quote / Custom');
    assert.equal(formatCataloguePrice(null, null, 'visit'), 'Quote (visit)');

    // 0-decimal JPY rejects decimals, accepts integers
    const jpyInvalid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Tea',
      currencyCode: 'JPY',
      priceAmount: '500.5',
    });
    assert.equal(jpyInvalid.valid, false);
    if (!jpyInvalid.valid) {
      assert.match(jpyInvalid.error, /JPY supports at most 0 decimal places/);
    }

    const jpyValid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Tea',
      currencyCode: 'JPY',
      priceAmount: '500.00',
    });
    assert.equal(jpyValid.valid, true);
    if (jpyValid.valid) {
      assert.equal(jpyValid.payload.priceAmount, 500);
      assert.equal(jpyValid.payload.currencyCode, 'JPY');
    }

    // 2-decimal USD rejects 3 decimals
    const usdInvalid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Cut',
      currencyCode: 'USD',
      priceAmount: '25.125',
    });
    assert.equal(usdInvalid.valid, false);
    if (!usdInvalid.valid) {
      assert.match(usdInvalid.error, /USD supports at most 2 decimal places/);
    }

    // 3-decimal KWD accepts 3 decimals, rejects 4
    const kwdValid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Tonic',
      currencyCode: 'KWD',
      priceAmount: '1.255',
    });
    assert.equal(kwdValid.valid, true);
    if (kwdValid.valid) {
      assert.equal(kwdValid.payload.priceAmount, 1.255);
    }

    const kwdInvalid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Tonic',
      currencyCode: 'KWD',
      priceAmount: '1.2554',
    });
    assert.equal(kwdInvalid.valid, false);
    if (!kwdInvalid.valid) {
      assert.match(kwdInvalid.error, /KWD supports at most 3 decimal places/);
    }

    // Reject unsupported/non-ISO currency & partial quote inputs
    const unsupportedCurrency = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Tonic',
      currencyCode: 'CLF',
      priceAmount: '10',
    });
    assert.equal(unsupportedCurrency.valid, false);
    if (!unsupportedCurrency.valid) {
      assert.match(unsupportedCurrency.error, /invalid or unsupported/);
    }

    const partialPrice = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      name: 'Quote Service',
      currencyCode: 'INR',
      priceAmount: '',
    });
    assert.equal(partialPrice.valid, false);

    // Quote-based offering allowed
    const quoteValid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      itemType: 'SERVICE',
      name: 'Custom Consultation',
      durationMinutes: '60',
      sku: 'SHOULD-BE-STRIPPED',
    });
    assert.equal(quoteValid.valid, true);
    if (quoteValid.valid) {
      assert.equal(quoteValid.payload.priceAmount, null);
      assert.equal(quoteValid.payload.currencyCode, null);
      assert.equal(quoteValid.payload.durationMinutes, 60);
      assert.equal(quoteValid.payload.sku, null);
    }

    // Product strips durationMinutes
    const productValid = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      itemType: 'PRODUCT',
      name: 'Shampoo',
      sku: 'SHP-01',
      durationMinutes: '30',
    });
    assert.equal(productValid.valid, true);
    if (productValid.valid) {
      assert.equal(productValid.payload.sku, 'SHP-01');
      assert.equal(productValid.payload.durationMinutes, null);
    }

    // Invalid service duration rejected
    const badDuration = validateCatalogueItemForm({
      ...toCatalogueItemFormValues(),
      itemType: 'SERVICE',
      name: 'Wash',
      durationMinutes: '0',
    });
    assert.equal(badDuration.valid, false);

    // Category form validation
    assert.equal(validateCategoryForm({ name: '   ', description: '' }).valid, false);
    const catOk = validateCategoryForm({ name: '  Care  ', description: '' });
    assert.equal(catOk.valid, true);
    if (catOk.valid) {
      assert.equal(catOk.payload.name, 'Care');
      assert.equal(catOk.payload.description, null);
    }
  });

  it('calls backend capability and catalogue endpoints with credentials and CSRF headers', async () => {
    (globalThis as { document?: { cookie: string } }).document = {
      cookie: 'XSRF-TOKEN=csrf-catalogue-token',
    };

    const calls: Array<{ url: string; method: string; csrf: string | null; body?: string }> = [];
    globalThis.fetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input.toString();
      const headers = new Headers(init?.headers);
      calls.push({
        url,
        method: init?.method ?? 'GET',
        csrf: headers.get('X-XSRF-TOKEN'),
        body: typeof init?.body === 'string' ? init.body : undefined,
      });

      if (url.includes('/catalogue/items') && (init?.method ?? 'GET') === 'GET') {
        return new Response(JSON.stringify(SAMPLE_PAGE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith('/capabilities')) {
        return new Response(JSON.stringify(CAPABILITIES_ENABLED), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.includes('/capabilities/CATALOGUE')) {
        return new Response(JSON.stringify(CAPABILITIES_ENABLED[0]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.includes('/catalogue/categories')) {
        return new Response(
          JSON.stringify(init?.method === 'POST' ? SAMPLE_CATEGORIES[0] : SAMPLE_CATEGORIES),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      return new Response(JSON.stringify(SAMPLE_ITEMS[0]), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    await listTenantCapabilities(TENANT_A);
    await updateTenantCapability(TENANT_A, 'CATALOGUE', { enabled: true });
    await listCatalogueCategories(TENANT_A, 'ACTIVE');
    await createCatalogueCategory(TENANT_A, { name: 'Hair', description: null });
    await listCatalogueItems(TENANT_A, {
      page: 1,
      size: 10,
      sort: 'name,asc',
      search: 'serum',
      itemType: 'PRODUCT',
      categoryId: CAT_PRODUCTS,
      status: 'ACTIVE',
      available: true,
    });
    await createCatalogueItem(TENANT_A, {
      itemType: 'PRODUCT',
      name: 'Serum',
      description: null,
      categoryId: CAT_PRODUCTS,
      sku: 'SKU-1',
      priceAmount: 500,
      currencyCode: 'JPY',
      unitLabel: 'bottle',
      durationMinutes: null,
      available: true,
    });
    await updateCatalogueItemAvailability(TENANT_A, ITEM_PRODUCT, { available: false });

    assert.equal(calls[0]?.method, 'GET');
    assert.match(calls[0]?.url ?? '', new RegExp(`/api/tenants/${TENANT_A}/capabilities$`));
    assert.equal(calls[1]?.method, 'PUT');
    assert.equal(calls[1]?.csrf, 'csrf-catalogue-token');
    assert.match(calls[2]?.url ?? '', /status=ACTIVE/);
    assert.equal(calls[3]?.method, 'POST');
    assert.equal(calls[3]?.csrf, 'csrf-catalogue-token');
    assert.match(
      calls[4]?.url ?? '',
      /page=1&size=10&sort=name%2Casc&search=serum&itemType=PRODUCT&categoryId=.*&status=ACTIVE&available=true/,
    );
    assert.equal(calls[5]?.method, 'POST');
    assert.equal(calls[6]?.method, 'PATCH');
    assert.equal(calls[6]?.csrf, 'csrf-catalogue-token');
  });

  it('scopes query keys by user and tenant and invalidates capability & catalogue caches', async () => {
    assert.notDeepEqual(
      catalogueKeys.capabilities(AUTH_USER.sub, TENANT_A),
      catalogueKeys.capabilities(AUTH_USER.sub, TENANT_B),
    );
    assert.notDeepEqual(
      catalogueKeys.items(AUTH_USER.sub, TENANT_A, {}),
      catalogueKeys.items('other-user', TENANT_A, {}),
    );

    const client = createSettledClient();
    client.setQueryData(
      tenantCapabilitiesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      CAPABILITIES_DISABLED,
    );
    client.setQueryData(
      catalogueItemsQueryOptions(AUTH_USER.sub, TENANT_A, {}).queryKey,
      SAMPLE_PAGE,
    );
    client.setQueryData(
      catalogueCategoriesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_CATEGORIES,
    );

    invalidateTenantCapabilities(client, AUTH_USER.sub, TENANT_A);
    assert.equal(
      client.getQueryState(tenantCapabilitiesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey)
        ?.isInvalidated,
      true,
    );
    assert.equal(
      client.getQueryState(catalogueItemsQueryOptions(AUTH_USER.sub, TENANT_A, {}).queryKey)
        ?.isInvalidated,
      true,
    );

    syncCatalogueItemAfterSave(client, AUTH_USER.sub, TENANT_A, SAMPLE_ITEMS[0]);
    assert.deepEqual(
      client.getQueryData(
        catalogueItemDetailQueryOptions(AUTH_USER.sub, TENANT_A, ITEM_PRODUCT).queryKey,
      ),
      SAMPLE_ITEMS[0],
    );
  });

  it('renders Capabilities page with OWNER controls, and nothing for other roles', () => {
    assert.equal(canManageCapabilities('OWNER'), true);
    assert.equal(canManageCapabilities('STAFF'), false);

    // OWNER with disabled capability sees Enable button
    const ownerDisabledClient = seedWorkspaceClient('OWNER', CAPABILITIES_DISABLED);
    const ownerDisabledHtml = renderWithLayout(
      ownerDisabledClient,
      `/workspaces/${TENANT_A}/capabilities`,
    );
    assert.match(ownerDisabledHtml, /Business Capabilities/);
    assert.match(ownerDisabledHtml, /Catalogue \(Products &amp; Services\)/);
    assert.match(ownerDisabledHtml, /Disabled/);
    assert.match(ownerDisabledHtml, /Enable capability/);
    assert.doesNotMatch(ownerDisabledHtml, /Open Catalogue/);
    // Navigation does NOT show Catalogue link when disabled, DOES show Capabilities link
    assert.match(ownerDisabledHtml, new RegExp(`/workspaces/${TENANT_A}/capabilities`));
    assert.doesNotMatch(ownerDisabledHtml, new RegExp(`href="/workspaces/${TENANT_A}/catalogue"`));

    // OWNER with enabled capability sees Disable button + Open Catalogue + nav link
    const adminEnabledClient = seedWorkspaceClient('OWNER', CAPABILITIES_ENABLED);
    const adminEnabledHtml = renderWithLayout(
      adminEnabledClient,
      `/workspaces/${TENANT_A}/capabilities`,
    );
    assert.match(adminEnabledHtml, /Enabled/);
    assert.match(adminEnabledHtml, /Disable capability/);
    assert.match(adminEnabledHtml, /Open Catalogue/);
    assert.match(adminEnabledHtml, new RegExp(`href="/workspaces/${TENANT_A}/catalogue"`));

    // Everyone else gets neither the page nor the link
    for (const role of ['STAFF'] as const) {
      const client = seedWorkspaceClient(role, CAPABILITIES_ENABLED);
      const html = renderWithLayout(client, `/workspaces/${TENANT_A}/capabilities`);
      assert.doesNotMatch(html, /Business Capabilities|Enable capability|Disable capability/);
      assert.doesNotMatch(html, new RegExp(`/workspaces/${TENANT_A}/(capabilities|settings)`));
    }
  });

  it('shows disabled-capability empty state on Catalogue page when CATALOGUE is disabled', () => {
    const ownerClient = seedWorkspaceClient('OWNER', CAPABILITIES_DISABLED);
    const ownerHtml = renderWithLayout(ownerClient, `/workspaces/${TENANT_A}/catalogue`);
    assert.match(ownerHtml, /Catalogue capability is disabled/);
    assert.match(ownerHtml, /Manage Capabilities/);
    assert.doesNotMatch(ownerHtml, /Add offering/);

    const managerClient = seedWorkspaceClient('STAFF', CAPABILITIES_DISABLED);
    const managerHtml = renderWithLayout(managerClient, `/workspaces/${TENANT_A}/catalogue`);
    assert.match(managerHtml, /Catalogue capability is disabled/);
    assert.match(managerHtml, /Ask the workspace owner/);
    assert.doesNotMatch(managerHtml, /Manage Capabilities/);
  });

  it('renders Catalogue page items, filters, pagination, categories, and role actions when enabled', () => {
    const manages = ['RECORDS_MANAGE' as const];
    assert.equal(canManageCatalogue({ role: 'OWNER' }), true);
    assert.equal(canManageCatalogue({ role: 'STAFF', permissions: manages }), true);
    assert.equal(canManageCatalogue({ role: 'STAFF' }), false);

    // An employee with the permission can manage catalogue & categories
    const managerClient = seedWorkspaceClient('STAFF', CAPABILITIES_ENABLED, TENANT_A, manages);
    managerClient.setQueryData(
      catalogueCategoriesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_CATEGORIES,
    );
    managerClient.setQueryData(
      catalogueItemsQueryOptions(AUTH_USER.sub, TENANT_A, {
        page: 0,
        size: 10,
        sort: 'name,asc',
      }).queryKey,
      SAMPLE_PAGE,
    );

    const managerHtml = renderWithLayout(managerClient, `/workspaces/${TENANT_A}/catalogue`);
    assert.match(managerHtml, /Add offering/);
    assert.match(managerHtml, /Argan Hair Serum/);
    assert.match(managerHtml, /Product/);
    assert.match(managerHtml, /SKU: SKU-ARGAN-01/);
    assert.match(managerHtml, /JPY 500 \/ bottle/);
    assert.match(managerHtml, /Express Blowout/);
    assert.match(managerHtml, /Service/);
    assert.match(managerHtml, /45 min/);
    assert.match(managerHtml, /KWD 1\.255 \/ session/);
    assert.match(managerHtml, /Bridal Consultation/);
    assert.match(managerHtml, /Quote \/ Custom/);
    assert.match(managerHtml, /Page 1 of 2 · 15 offerings/);
    assert.match(managerHtml, /New category/);
    assert.match(managerHtml, /Hair Styling/);
    assert.match(managerHtml, /Mark unavailable/);

    // STAFF gets read-only view
    const staffClient = seedWorkspaceClient('STAFF', CAPABILITIES_ENABLED);
    staffClient.setQueryData(
      catalogueCategoriesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_CATEGORIES,
    );
    staffClient.setQueryData(
      catalogueItemsQueryOptions(AUTH_USER.sub, TENANT_A, {
        page: 0,
        size: 10,
        sort: 'name,asc',
      }).queryKey,
      SAMPLE_PAGE,
    );

    const staffHtml = renderWithLayout(staffClient, `/workspaces/${TENANT_A}/catalogue`);
    assert.match(staffHtml, /Read-only view/);
    assert.match(staffHtml, /Argan Hair Serum/);
    assert.doesNotMatch(staffHtml, /Add offering/);
    assert.doesNotMatch(staffHtml, /New category/);
    assert.doesNotMatch(staffHtml, /Mark unavailable/);
    assert.doesNotMatch(staffHtml, /Deactivate/);
  });

  it('renders conditional Product/Service fields in CatalogueItemForm and gates Create/Detail pages', async () => {
    // Product form renders SKU and omits Duration, and starts with no currency selected
    const productFormHtml = renderToStaticMarkup(
      <MemoryRouter>
        <CatalogueItemForm
          initialValues={toCatalogueItemFormValues()}
          categories={SAMPLE_CATEGORIES}
          isEditing={false}
          isSubmitting={false}
          serverError={null}
          submitLabel="Create offering"
          onSubmit={() => undefined}
        />
      </MemoryRouter>,
    );
    assert.match(productFormHtml, /SKU \(optional\)/);
    assert.doesNotMatch(productFormHtml, /Duration in minutes/);
    assert.match(productFormHtml, /No currency \(Quote \/ Custom\)/);

    // Service form renders Duration and omits SKU
    const serviceFormHtml = renderToStaticMarkup(
      <MemoryRouter>
        <CatalogueItemForm
          initialValues={toCatalogueItemFormValues(SAMPLE_ITEMS[1])}
          categories={SAMPLE_CATEGORIES}
          isEditing={true}
          isSubmitting={false}
          serverError={null}
          submitLabel="Save changes"
          onSubmit={() => undefined}
        />
      </MemoryRouter>,
    );
    assert.match(serviceFormHtml, /Duration in minutes/);
    assert.doesNotMatch(serviceFormHtml, /SKU \(optional\)/);
    assert.match(serviceFormHtml, /1\.255/);

    // Create page blocks STAFF
    const staffClient = seedWorkspaceClient('STAFF', CAPABILITIES_ENABLED);
    const staffCreateHtml = renderWithLayout(
      staffClient,
      `/workspaces/${TENANT_A}/catalogue/new`,
    );
    assert.match(staffCreateHtml, /Read-only access/);
    assert.doesNotMatch(staffCreateHtml, /Create offering/);

    // Detail page shows item details cleanly for OWNER and read-only for STAFF
    const ownerClient = seedWorkspaceClient('OWNER', CAPABILITIES_ENABLED);
    ownerClient.setQueryData(
      catalogueCategoriesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_CATEGORIES,
    );
    ownerClient.setQueryData(
      catalogueItemDetailQueryOptions(AUTH_USER.sub, TENANT_A, ITEM_SERVICE).queryKey,
      SAMPLE_ITEMS[1],
    );
    const ownerDetailHtml = renderWithLayout(
      ownerClient,
      `/workspaces/${TENANT_A}/catalogue/${ITEM_SERVICE}`,
    );
    assert.match(ownerDetailHtml, /Express Blowout/);
    assert.match(ownerDetailHtml, /Edit details/);
    assert.match(ownerDetailHtml, /45 minutes/);
    assert.match(ownerDetailHtml, /Hair Styling/);

    // Detail page handles 404 cleanly
    const notFoundClient = seedWorkspaceClient('OWNER', CAPABILITIES_ENABLED);
    notFoundClient.setQueryData(
      catalogueCategoriesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_CATEGORIES,
    );
    await assert.rejects(() =>
      notFoundClient.fetchQuery({
        queryKey: catalogueItemDetailQueryOptions(AUTH_USER.sub, TENANT_A, ITEM_PRODUCT).queryKey,
        queryFn: async () => {
          throw { status: 404, message: 'Catalogue item not found' };
        },
        retry: false,
      }),
    );
    const notFoundHtml = renderWithLayout(
      notFoundClient,
      `/workspaces/${TENANT_A}/catalogue/${ITEM_PRODUCT}`,
    );
    assert.match(notFoundHtml, /Offering not found/);

    // Catalogue page handles 409 Conflict from backend by displaying disabled capability state
    const conflictClient = seedWorkspaceClient('OWNER', CAPABILITIES_ENABLED);
    conflictClient.setQueryData(
      catalogueCategoriesQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_CATEGORIES,
    );
    await assert.rejects(() =>
      conflictClient.fetchQuery({
        queryKey: catalogueItemsQueryOptions(AUTH_USER.sub, TENANT_A, {
          page: 0,
          size: 10,
          sort: 'name,asc',
        }).queryKey,
        queryFn: async () => {
          throw { status: 409, message: 'Capability CATALOGUE is disabled' };
        },
        retry: false,
      }),
    );
    const conflictHtml = renderWithLayout(
      conflictClient,
      `/workspaces/${TENANT_A}/catalogue`,
    );
    assert.match(conflictHtml, /Catalogue capability is disabled/);
    assert.match(conflictHtml, /Manage Capabilities/);
  });

  it('handles 403, 409, and 401 catalogue mutation errors cleanly', async () => {
    const client = createSettledClient();
    let refreshed = false;

    const forbiddenMsg = await handleCatalogueMutationError(
      { status: 403, message: 'Only owners or admins can update capabilities' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => AUTH_USER,
      'Fallback',
    );
    assert.match(forbiddenMsg, /Only owners or admins/);

    const conflictMsg = await handleCatalogueMutationError(
      { status: 409, message: 'Capability CATALOGUE is disabled for this tenant' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => AUTH_USER,
      'Fallback',
    );
    assert.match(conflictMsg, /disabled/);

    const unauthorizedMsg = await handleCatalogueMutationError(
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
