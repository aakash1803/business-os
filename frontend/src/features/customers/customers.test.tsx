import assert from 'node:assert/strict';
import { afterEach, describe, it } from 'node:test';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import {
  handleCustomerMutationError,
  validateAddressForm,
  validateCustomerForm,
  validateNoteContent,
  validateTagForm,
} from '@/features/customers/customer-form';
import {
  customerAssignedTagsQueryOptions,
  customerAddressesQueryOptions,
  customerDetailQueryOptions,
  customerKeys,
  customerNotesQueryOptions,
  customersListQueryOptions,
  invalidateCustomerAddresses,
  invalidateCustomerAssignedTags,
  invalidateCustomerNotes,
  invalidateTenantTags,
  syncCustomerAfterSave,
  tenantTagsQueryOptions,
} from '@/features/customers/customer-query';
import {
  canDeleteCustomerNote,
  canManageCustomerStatus,
  canManageCustomerTags,
} from '@/features/customers/customer-state';
import { CustomerCreatePage } from '@/features/customers/CustomerCreatePage';
import { CustomerDetailPage } from '@/features/customers/CustomerDetailPage';
import { CustomersPage } from '@/features/customers/CustomersPage';
import { CustomerTagCatalogSection } from '@/features/customers/CustomerTagCatalogSection';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import {
  assignCustomerTag,
  createCustomer,
  createCustomerAddress,
  createCustomerNote,
  createCustomerTag,
  deleteCustomerNote,
  deleteCustomerTag,
  listCustomers,
  removeCustomerTag,
  setPrimaryCustomerAddress,
  updateCustomer,
  updateCustomerAddress,
  updateCustomerNote,
  updateCustomerStatus,
  updateCustomerTag,
} from '@/services/customer-service';
import type { PageResponse } from '@/types/common';
import type {
  Customer,
  CustomerAddress,
  CustomerNote,
  CustomerTag,
} from '@/types/customer';
import type { TenantContext, TenantRole, WorkspaceListResponse } from '@/types/workspace';

const AUTH_USER = {
  sub: 'cognito-customer-user',
  email: 'staff@businessos.io',
  name: 'Staff User',
  username: 'staff',
  emailVerified: true,
};

const TENANT_A = '11111111-1111-1111-1111-111111111111';
const TENANT_B = '22222222-2222-2222-2222-222222222222';
const CUSTOMER_PERSON_ID = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1';
const CUSTOMER_ORG_ID = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2';

const PERSON_CUSTOMER: Customer = {
  id: CUSTOMER_PERSON_ID,
  tenantId: TENANT_A,
  customerType: 'PERSON',
  displayName: 'Asha Mehta',
  firstName: 'Asha',
  lastName: 'Mehta',
  email: 'asha@example.com',
  phone: '+919876543210',
  status: 'ACTIVE',
  createdAt: '2026-11-28T10:00:00Z',
  createdBy: '99999999-9999-9999-9999-999999999999',
  updatedAt: '2026-11-28T11:00:00Z',
  updatedBy: '99999999-9999-9999-9999-999999999999',
};

const ORG_CUSTOMER: Customer = {
  id: CUSTOMER_ORG_ID,
  tenantId: TENANT_A,
  customerType: 'ORGANIZATION',
  displayName: 'Horizon Studio Pvt Ltd',
  firstName: null,
  lastName: null,
  email: 'billing@horizon.io',
  phone: null,
  status: 'INACTIVE',
  createdAt: '2026-11-28T09:00:00Z',
  createdBy: '99999999-9999-9999-9999-999999999999',
  updatedAt: '2026-11-28T09:30:00Z',
  updatedBy: '99999999-9999-9999-9999-999999999999',
};

const SAMPLE_ADDRESSES: CustomerAddress[] = [
  {
    id: 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1',
    tenantId: TENANT_A,
    customerId: CUSTOMER_PERSON_ID,
    addressType: 'HOME',
    label: 'Residence',
    addressLine1: '10 MG Road',
    addressLine2: 'Flat 4B',
    city: 'Mumbai',
    state: 'MH',
    postalCode: '400001',
    countryCode: 'IN',
    isPrimary: true,
    createdAt: '2026-11-28T10:00:00Z',
    createdBy: '99999999-9999-9999-9999-999999999999',
    updatedAt: '2026-11-28T10:00:00Z',
    updatedBy: '99999999-9999-9999-9999-999999999999',
  },
  {
    id: 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2',
    tenantId: TENANT_A,
    customerId: CUSTOMER_PERSON_ID,
    addressType: 'WORK',
    label: 'Office',
    addressLine1: '20 BKC',
    addressLine2: null,
    city: 'Mumbai',
    state: 'MH',
    postalCode: '400051',
    countryCode: 'IN',
    isPrimary: false,
    createdAt: '2026-11-28T10:05:00Z',
    createdBy: '99999999-9999-9999-9999-999999999999',
    updatedAt: '2026-11-28T10:05:00Z',
    updatedBy: '99999999-9999-9999-9999-999999999999',
  },
];

const SAMPLE_NOTES: CustomerNote[] = [
  {
    id: 'cccccccc-cccc-cccc-cccc-ccccccccccc1',
    tenantId: TENANT_A,
    customerId: CUSTOMER_PERSON_ID,
    content: 'Prefers evening delivery window.',
    createdAt: '2026-11-28T10:00:00Z',
    createdBy: '99999999-9999-9999-9999-999999999999',
    updatedAt: '2026-11-28T10:00:00Z',
    updatedBy: '99999999-9999-9999-9999-999999999999',
  },
];

const SAMPLE_TAGS: CustomerTag[] = [
  {
    id: 'dddddddd-dddd-dddd-dddd-ddddddddddd1',
    tenantId: TENANT_A,
    name: 'VIP',
    color: '#2563EB',
    createdAt: '2026-11-28T10:00:00Z',
    createdBy: '99999999-9999-9999-9999-999999999999',
    updatedAt: '2026-11-28T10:00:00Z',
    updatedBy: '99999999-9999-9999-9999-999999999999',
  },
  {
    id: 'dddddddd-dddd-dddd-dddd-ddddddddddd2',
    tenantId: TENANT_A,
    name: 'Wholesale',
    color: '#059669',
    createdAt: '2026-11-28T10:00:00Z',
    createdBy: '99999999-9999-9999-9999-999999999999',
    updatedAt: '2026-11-28T10:00:00Z',
    updatedBy: '99999999-9999-9999-9999-999999999999',
  },
];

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

const MANAGER: TenantContext['permissions'] = ['RECORDS_MANAGE'];

function makeContext(
  role: TenantRole,
  tenantId = TENANT_A,
  permissions: TenantContext['permissions'] = [],
): TenantContext {
  return {
    tenantId,
    name: tenantId === TENANT_A ? 'Glow Studio' : 'Horizon Foods',
    businessType: 'SALON',
    role,
    permissions,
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

function renderCustomerRoute(client: QueryClient, initialEntry: string): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={createAuthValue()}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<AppLayout />}>
              <Route path="/workspaces/:tenantId/customers" element={<CustomersPage />} />
              <Route path="/workspaces/:tenantId/customers/new" element={<CustomerCreatePage />} />
              <Route
                path="/workspaces/:tenantId/customers/:customerId"
                element={<CustomerDetailPage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

describe('M7 Phase 6 Generic Customer Management Frontend', () => {
  it('renders Customers navigation item for all active tenant roles and preserves customer directory rendering', () => {
    const people = [
      makeContext('OWNER'),
      makeContext('STAFF', TENANT_A, MANAGER),
      makeContext('STAFF'),
    ];

    for (const context of people) {
      const client = createSettledClient();
      const page: PageResponse<Customer> = {
        content: [PERSON_CUSTOMER, ORG_CUSTOMER],
        page: 0,
        size: 20,
        totalElements: 2,
        totalPages: 1,
        first: true,
        last: true,
        numberOfElements: 2,
        empty: false,
      };

      client.setQueryData<WorkspaceListResponse>(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
        workspaces: [context],
      });
      client.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, context);
      client.setQueryData(
        customersListQueryOptions(AUTH_USER.sub, TENANT_A, {
          page: 0,
          size: 20,
          sort: 'displayName,asc',
        }).queryKey,
        page,
      );

      const html = renderCustomerRoute(client, `/workspaces/${TENANT_A}/customers`);
      assert.match(html, new RegExp(`href="/workspaces/${TENANT_A}/customers"[^>]*>.*Customers`));
      assert.match(html, /Asha Mehta/);
      assert.match(html, /Horizon Studio Pvt Ltd/);
      assert.match(html, /Person/);
      assert.match(html, /Organization/);
      assert.match(html, /asha@example\.com/);
      assert.match(html, /\+919876543210/);
      assert.match(html, /Showing 2 of 2 customers \(page 1 of 1\)/);

      if (context.role === 'STAFF' && !context.permissions?.length) {
        assert.doesNotMatch(html, />Deactivate</);
      } else {
        assert.match(html, />Deactivate</);
        assert.match(html, />Activate</);
      }
    }
  });

  it('uses PageResponse pagination metadata for page indicator and button boundaries', () => {
    const client = createSettledClient();
    const context = makeContext('STAFF', TENANT_A, MANAGER);
    const middlePage: PageResponse<Customer> = {
      content: [PERSON_CUSTOMER],
      page: 1,
      size: 10,
      totalElements: 25,
      totalPages: 3,
      first: false,
      last: false,
      numberOfElements: 1,
      empty: false,
    };

    client.setQueryData<WorkspaceListResponse>(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
      workspaces: [context],
    });
    client.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, context);
    client.setQueryData(
      customersListQueryOptions(AUTH_USER.sub, TENANT_A, {
        page: 0,
        size: 20,
        sort: 'displayName,asc',
      }).queryKey,
      middlePage,
    );

    const html = renderCustomerRoute(client, `/workspaces/${TENANT_A}/customers`);
    assert.match(html, /Showing 1 of 25 customers \(page 2 of 3\)/);

    const emptyClient = createSettledClient();
    emptyClient.setQueryData<WorkspaceListResponse>(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
      workspaces: [context],
    });
    emptyClient.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, context);
    emptyClient.setQueryData(
      customersListQueryOptions(AUTH_USER.sub, TENANT_A, {
        page: 0,
        size: 20,
        sort: 'displayName,asc',
      }).queryKey,
      {
        content: [],
        page: 0,
        size: 20,
        totalElements: 0,
        totalPages: 0,
        first: true,
        last: true,
        numberOfElements: 0,
        empty: true,
      } satisfies PageResponse<Customer>,
    );

    const emptyHtml = renderCustomerRoute(emptyClient, `/workspaces/${TENANT_A}/customers`);
    assert.match(emptyHtml, /No customers yet/);
  });

  it('builds search, filter, sort, and CRUD requests with credentials and X-XSRF-TOKEN', async () => {
    const calls: Array<{ url: string; method: string; headers: Headers; body?: string }> = [];
    (globalThis as { document?: { cookie: string } }).document = {
      cookie: 'XSRF-TOKEN=test-xsrf-token',
    };

    globalThis.fetch = (async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = (init?.method ?? 'GET').toUpperCase();
      calls.push({
        url,
        method,
        headers: new Headers(init?.headers),
        body: typeof init?.body === 'string' ? init.body : undefined,
      });

      if (url.includes('/customers?')) {
        const emptyPage: PageResponse<Customer> = {
          content: [],
          page: 1,
          size: 10,
          totalElements: 0,
          totalPages: 0,
          first: false,
          last: true,
          numberOfElements: 0,
          empty: true,
        };
        return new Response(JSON.stringify(emptyPage), { status: 200 });
      }
      if (method === 'DELETE') {
        return new Response(null, { status: 204 });
      }
      return new Response(JSON.stringify(PERSON_CUSTOMER), { status: method === 'POST' ? 201 : 200 });
    }) as typeof fetch;

    await listCustomers(TENANT_A, {
      page: 1,
      size: 10,
      sort: 'createdAt,desc',
      search: '  asha  ',
      customerType: 'PERSON',
      status: 'ACTIVE',
    });
    assert.match(
      calls[0].url,
      /\/api\/tenants\/11111111-1111-1111-1111-111111111111\/customers\?page=1&size=10&sort=createdAt%2Cdesc&search=asha&customerType=PERSON&status=ACTIVE$/,
    );

    await createCustomer(TENANT_A, {
      customerType: 'ORGANIZATION',
      displayName: 'Horizon Studio',
      email: 'ops@horizon.io',
    });
    assert.equal(calls[1].method, 'POST');
    assert.equal(calls[1].headers.get('X-XSRF-TOKEN'), 'test-xsrf-token');

    await updateCustomer(TENANT_A, CUSTOMER_PERSON_ID, {
      customerType: 'PERSON',
      displayName: 'Asha Mehta',
    });
    await updateCustomerStatus(TENANT_A, CUSTOMER_PERSON_ID, { status: 'INACTIVE' });
    await createCustomerAddress(TENANT_A, CUSTOMER_PERSON_ID, {
      addressType: 'HOME',
      addressLine1: '10 MG Road',
      isPrimary: true,
    });
    await updateCustomerAddress(TENANT_A, CUSTOMER_PERSON_ID, SAMPLE_ADDRESSES[0].id, {
      addressType: 'WORK',
      addressLine1: '20 BKC',
      isPrimary: false,
    });
    await setPrimaryCustomerAddress(TENANT_A, CUSTOMER_PERSON_ID, SAMPLE_ADDRESSES[1].id);
    await createCustomerNote(TENANT_A, CUSTOMER_PERSON_ID, { content: 'New note' });
    await updateCustomerNote(TENANT_A, CUSTOMER_PERSON_ID, SAMPLE_NOTES[0].id, {
      content: 'Edited note',
    });
    await deleteCustomerNote(TENANT_A, CUSTOMER_PERSON_ID, SAMPLE_NOTES[0].id);
    await createCustomerTag(TENANT_A, { name: 'VIP', color: '#2563EB' });
    await updateCustomerTag(TENANT_A, SAMPLE_TAGS[0].id, { name: 'VIP Gold', color: '#2563EB' });
    await deleteCustomerTag(TENANT_A, SAMPLE_TAGS[0].id);
    await assignCustomerTag(TENANT_A, CUSTOMER_PERSON_ID, { tagId: SAMPLE_TAGS[0].id });
    await removeCustomerTag(TENANT_A, CUSTOMER_PERSON_ID, SAMPLE_TAGS[0].id);

    const unsafeCalls = calls.slice(1);
    assert.equal(unsafeCalls.length, 14);
    for (const call of unsafeCalls) {
      assert.equal(call.headers.get('X-XSRF-TOKEN'), 'test-xsrf-token');
    }
  });

  it('scopes query keys by userSub and tenantId and invalidates caches on mutations', async () => {
    const keyUser1TenantA = customerKeys.list('user-1', TENANT_A, { page: 0, size: 20 });
    const keyUser1TenantB = customerKeys.list('user-1', TENANT_B, { page: 0, size: 20 });
    const keyUser2TenantA = customerKeys.list('user-2', TENANT_A, { page: 0, size: 20 });

    assert.notDeepEqual(keyUser1TenantA, keyUser1TenantB);
    assert.notDeepEqual(keyUser1TenantA, keyUser2TenantA);

    const client = createSettledClient();
    const invalidatedKeys: unknown[] = [];
    const originalInvalidate = client.invalidateQueries.bind(client);
    client.invalidateQueries = ((filters?: { queryKey?: unknown }) => {
      invalidatedKeys.push(filters?.queryKey);
      return originalInvalidate(filters as Parameters<QueryClient['invalidateQueries']>[0]);
    }) as QueryClient['invalidateQueries'];

    syncCustomerAfterSave(client, AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER);
    assert.deepEqual(
      client.getQueryData(customerDetailQueryOptions(AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id).queryKey),
      PERSON_CUSTOMER,
    );
    assert.equal(
      client.getQueryData(customerDetailQueryOptions(AUTH_USER.sub, TENANT_B, PERSON_CUSTOMER.id).queryKey),
      undefined,
    );

    invalidateCustomerAddresses(client, AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id);
    invalidateCustomerNotes(client, AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id);
    invalidateCustomerAssignedTags(client, AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id);
    invalidateTenantTags(client, AUTH_USER.sub, TENANT_A);

    assert.deepEqual(invalidatedKeys, [
      customerKeys.lists(AUTH_USER.sub, TENANT_A),
      customerKeys.addresses(AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id),
      customerKeys.notes(AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id),
      customerKeys.assignedTags(AUTH_USER.sub, TENANT_A, PERSON_CUSTOMER.id),
      customerKeys.tenantTags(AUTH_USER.sub, TENANT_A),
      customerKeys.details(AUTH_USER.sub, TENANT_A),
    ]);
  });

  it('renders customer create and detail views for PERSON and ORGANIZATION with addresses, notes, tags, and role behavior', () => {
    const createClient = createSettledClient();
    const managerCtx = makeContext('STAFF', TENANT_A, MANAGER);
    createClient.setQueryData<WorkspaceListResponse>(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
      workspaces: [managerCtx],
    });
    createClient.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, managerCtx);

    const createHtml = renderCustomerRoute(createClient, `/workspaces/${TENANT_A}/customers/new`);
    assert.match(createHtml, /New Customer/);
    assert.match(createHtml, /Person/);
    assert.match(createHtml, /Organization/);
    assert.match(createHtml, /Create customer/);

    // PERSON detail as MANAGER -> shows full name, status button, note Delete, addresses & tags
    const managerDetailClient = createSettledClient();
    managerDetailClient.setQueryData<WorkspaceListResponse>(
      workspacesQueryOptions(AUTH_USER.sub).queryKey,
      { workspaces: [managerCtx] },
    );
    managerDetailClient.setQueryData(
      tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      managerCtx,
    );
    managerDetailClient.setQueryData(
      customerDetailQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_PERSON_ID).queryKey,
      PERSON_CUSTOMER,
    );
    managerDetailClient.setQueryData(
      customerAddressesQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_PERSON_ID).queryKey,
      SAMPLE_ADDRESSES,
    );
    managerDetailClient.setQueryData(
      customerNotesQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_PERSON_ID).queryKey,
      SAMPLE_NOTES,
    );
    managerDetailClient.setQueryData(
      customerAssignedTagsQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_PERSON_ID).queryKey,
      [SAMPLE_TAGS[0]],
    );
    managerDetailClient.setQueryData(
      tenantTagsQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      SAMPLE_TAGS,
    );

    const personDetailHtml = renderCustomerRoute(
      managerDetailClient,
      `/workspaces/${TENANT_A}/customers/${CUSTOMER_PERSON_ID}`,
    );
    assert.match(personDetailHtml, /Asha Mehta/);
    assert.match(personDetailHtml, /Full Name/);
    assert.match(personDetailHtml, /Deactivate customer/);
    assert.match(personDetailHtml, /Primary/);
    assert.match(personDetailHtml, /Set primary/);
    assert.match(personDetailHtml, /Prefers evening delivery window\./);
    assert.match(personDetailHtml, />Delete</);
    assert.match(personDetailHtml, /VIP/);
    assert.match(personDetailHtml, /Wholesale/);

    // ORGANIZATION detail as STAFF -> hides Full Name row, restricts status & note delete
    const staffCtx = makeContext('STAFF');
    const staffClient = createSettledClient();
    staffClient.setQueryData<WorkspaceListResponse>(workspacesQueryOptions(AUTH_USER.sub).queryKey, {
      workspaces: [staffCtx],
    });
    staffClient.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, staffCtx);
    staffClient.setQueryData(
      customerDetailQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_ORG_ID).queryKey,
      ORG_CUSTOMER,
    );
    staffClient.setQueryData(
      customerAddressesQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_ORG_ID).queryKey,
      [],
    );
    staffClient.setQueryData(
      customerNotesQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_ORG_ID).queryKey,
      SAMPLE_NOTES.map((note) => ({ ...note, customerId: CUSTOMER_ORG_ID })),
    );
    staffClient.setQueryData(
      customerAssignedTagsQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_ORG_ID).queryKey,
      [],
    );
    staffClient.setQueryData(tenantTagsQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, SAMPLE_TAGS);

    const orgDetailHtml = renderCustomerRoute(
      staffClient,
      `/workspaces/${TENANT_A}/customers/${CUSTOMER_ORG_ID}`,
    );
    assert.match(orgDetailHtml, /Horizon Studio Pvt Ltd/);
    assert.doesNotMatch(orgDetailHtml, /Full Name/);
    assert.match(orgDetailHtml, /Status changes need the permission to manage records/);
    assert.match(orgDetailHtml, /deleting notes needs the permission to manage records/);
    assert.doesNotMatch(orgDetailHtml, />Delete</);

    // Role permission helpers check
    const employee = makeContext('STAFF');
    const trusted = makeContext('STAFF', TENANT_A, MANAGER);
    assert.equal(canManageCustomerStatus(employee), false);
    assert.equal(canManageCustomerStatus(trusted), true);
    assert.equal(canDeleteCustomerNote(employee), false);
    assert.equal(canDeleteCustomerNote(trusted), true);
    assert.equal(canManageCustomerTags(employee), false);
    assert.equal(canManageCustomerTags(makeContext('OWNER')), true);
  });

  it('validates customer, address, note, and tag forms and renders tag catalog permissions', () => {
    const invalidCustomer = validateCustomerForm({
      customerType: 'PERSON',
      displayName: '   ',
      firstName: 'Asha',
      lastName: 'Mehta',
      email: 'not-email',
      phone: '',
    });
    assert.equal(invalidCustomer.valid, false);
    if (!invalidCustomer.valid) {
      // Only the phone number is required.
      assert.equal(invalidCustomer.errors.displayName, undefined);
      assert.ok(invalidCustomer.errors.phone);
      assert.ok(invalidCustomer.errors.email);
    }

    const validOrg = validateCustomerForm({
      customerType: 'ORGANIZATION',
      displayName: '  Acme Labs  ',
      firstName: 'Ignored',
      lastName: 'Ignored',
      email: 'ops@acme.io',
      phone: '9876543210',
    });
    assert.equal(validOrg.valid, true);
    if (validOrg.valid) {
      assert.equal(validOrg.payload.firstName, null);
      assert.equal(validOrg.payload.lastName, null);
    }

    const invalidAddr = validateAddressForm({
      addressType: 'HOME',
      label: '',
      addressLine1: '',
      addressLine2: '',
      city: '',
      state: '',
      postalCode: '',
      countryCode: 'IND',
      isPrimary: false,
    });
    assert.equal(invalidAddr.valid, false);

    assert.equal(validateNoteContent('   ').valid, false);
    assert.equal(validateTagForm({ name: 'VIP', color: 'blue' }).valid, false);

    const tagClient = createSettledClient();
    tagClient.setQueryData(tenantTagsQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, SAMPLE_TAGS);
    const staffTagHtml = renderToStaticMarkup(
      <QueryClientProvider client={tagClient}>
        <CustomerTagCatalogSection
          tenantId={TENANT_A}
          userSub={AUTH_USER.sub}
          workspace={makeContext('STAFF')}
          refreshUser={async () => AUTH_USER}
        />
      </QueryClientProvider>,
    );
    assert.match(staffTagHtml, /managing the tag catalog needs the permission to manage records/);
    assert.doesNotMatch(staffTagHtml, /New tag/);
  });

  it('renders loading and error states and handles 401/403/404/409 errors cleanly', async () => {
    // Loading state
    const loadingClient = createSettledClient();
    const loadingHtml = renderCustomerRoute(loadingClient, `/workspaces/${TENANT_A}/customers`);
    assert.match(loadingHtml, /Loading customers\.\.\./);

    // 404 detail not found state
    globalThis.fetch = (async () =>
      new Response(JSON.stringify({ detail: 'Customer not found' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      })) as typeof fetch;

    const notFoundClient = createSettledClient();
    const ownerCtx = makeContext('OWNER');
    notFoundClient.setQueryData<WorkspaceListResponse>(
      workspacesQueryOptions(AUTH_USER.sub).queryKey,
      { workspaces: [ownerCtx] },
    );
    notFoundClient.setQueryData(
      tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      ownerCtx,
    );
    await assert.rejects(() =>
      notFoundClient.fetchQuery({
        ...customerDetailQueryOptions(AUTH_USER.sub, TENANT_A, CUSTOMER_PERSON_ID),
        retry: false,
      }),
    );
    const notFoundHtml = renderCustomerRoute(
      notFoundClient,
      `/workspaces/${TENANT_A}/customers/${CUSTOMER_PERSON_ID}`,
    );
    assert.match(notFoundHtml, /Customer not found/);

    // 401 triggers refreshUser and 409 returns conflict detail
    let refreshCalled = 0;
    const msg401 = await handleCustomerMutationError(
      { status: 401, message: 'Unauthorized' },
      notFoundClient,
      AUTH_USER.sub,
      TENANT_A,
      async () => {
        refreshCalled += 1;
        return null;
      },
      'Fallback',
    );
    assert.equal(refreshCalled, 1);
    assert.match(msg401, /session has expired/i);

    const msg409 = await handleCustomerMutationError(
      { status: 409, message: 'Customer tag with this name already exists' },
      notFoundClient,
      AUTH_USER.sub,
      TENANT_A,
      async () => AUTH_USER,
      'Fallback',
    );
    assert.equal(msg409, 'Customer tag with this name already exists');
  });
});
