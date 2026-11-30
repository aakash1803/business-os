import assert from 'node:assert/strict';
import { afterEach, describe, it } from 'node:test';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import {
  createEmptyShift,
  DAY_OF_WEEK_LABELS,
  DAYS_OF_WEEK,
  handleOperatingMutationError,
  toExceptionFormValues,
  toTimeInputValue,
  toWeeklyFormValues,
  validateExceptionForm,
  validateWeeklyScheduleForm,
  type DayFormValue,
} from '@/features/operating/operating-form';
import {
  invalidateOperatingExceptions,
  operatingExceptionsQueryOptions,
  operatingKeys,
  syncWeeklyScheduleCache,
  weeklyOperatingScheduleQueryOptions,
} from '@/features/operating/operating-query';
import { OperatingSchedulePage } from '@/features/operating/OperatingSchedulePage';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import {
  createOperatingScheduleException,
  deleteOperatingScheduleException,
  getWeeklyOperatingSchedule,
  listOperatingScheduleExceptions,
  replaceWeeklyOperatingSchedule,
  updateOperatingScheduleException,
} from '@/services/operating-service';
import type {
  OperatingScheduleException,
  WeeklyOperatingSchedule,
} from '@/types/operating';
import type { TenantContext, TenantRole, WorkspaceListResponse } from '@/types/workspace';

const AUTH_USER = {
  sub: 'cognito-operating-user',
  email: 'owner@businessos.io',
  name: 'Owner User',
  username: 'owner',
  emailVerified: true,
};

const TENANT_A = '11111111-1111-1111-1111-111111111111';
const TENANT_B = '22222222-2222-2222-2222-222222222222';
const EXCEPTION_ID_1 = 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee1';
const EXCEPTION_ID_2 = 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee2';

const SAMPLE_WEEKLY_SCHEDULE: WeeklyOperatingSchedule = {
  tenantId: TENANT_A,
  timezone: 'Asia/Kolkata',
  configured: true,
  days: [
    {
      dayOfWeek: 'MONDAY',
      workingDay: true,
      shifts: [
        {
          id: '10000000-0000-0000-0000-000000000001',
          shiftIndex: 0,
          openTime: '09:00:00',
          closeTime: '13:00:00',
          label: 'Morning Shift',
        },
        {
          id: '10000000-0000-0000-0000-000000000002',
          shiftIndex: 1,
          openTime: '13:00:00',
          closeTime: '18:00:00',
          label: 'Afternoon Shift',
        },
      ],
    },
    {
      dayOfWeek: 'TUESDAY',
      workingDay: true,
      shifts: [
        {
          id: '10000000-0000-0000-0000-000000000003',
          shiftIndex: 0,
          openTime: '09:00:00',
          closeTime: '17:00:00',
          label: null,
        },
      ],
    },
    {
      dayOfWeek: 'WEDNESDAY',
      workingDay: true,
      shifts: [
        {
          id: '10000000-0000-0000-0000-000000000004',
          shiftIndex: 0,
          openTime: '09:00:00',
          closeTime: '17:00:00',
          label: null,
        },
      ],
    },
    {
      dayOfWeek: 'THURSDAY',
      workingDay: true,
      shifts: [
        {
          id: '10000000-0000-0000-0000-000000000005',
          shiftIndex: 0,
          openTime: '09:00:00',
          closeTime: '17:00:00',
          label: null,
        },
      ],
    },
    {
      dayOfWeek: 'FRIDAY',
      workingDay: true,
      shifts: [
        {
          id: '10000000-0000-0000-0000-000000000006',
          shiftIndex: 0,
          openTime: '09:00:00',
          closeTime: '17:00:00',
          label: null,
        },
      ],
    },
    {
      dayOfWeek: 'SATURDAY',
      workingDay: false,
      shifts: [],
    },
    {
      dayOfWeek: 'SUNDAY',
      workingDay: false,
      shifts: [],
    },
  ],
};

const UNCONFIGURED_WEEKLY_SCHEDULE: WeeklyOperatingSchedule = {
  tenantId: TENANT_A,
  timezone: 'UTC',
  configured: false,
  days: DAYS_OF_WEEK.map((dayOfWeek) => ({
    dayOfWeek,
    workingDay: false,
    shifts: [],
  })),
};

const SAMPLE_EXCEPTIONS: OperatingScheduleException[] = [
  {
    id: EXCEPTION_ID_1,
    tenantId: TENANT_A,
    exceptionDate: '2026-12-25',
    exceptionType: 'CLOSED',
    reason: 'Christmas Day',
    shifts: [],
    createdAt: '2026-11-30T10:00:00Z',
    updatedAt: '2026-11-30T10:00:00Z',
  },
  {
    id: EXCEPTION_ID_2,
    tenantId: TENANT_A,
    exceptionDate: '2026-12-31',
    exceptionType: 'MODIFIED_HOURS',
    reason: 'New Year Eve',
    shifts: [
      {
        id: '20000000-0000-0000-0000-000000000001',
        shiftIndex: 0,
        openTime: '10:00:00',
        closeTime: '14:00:00',
        label: 'Short Day',
      },
      {
        id: '20000000-0000-0000-0000-000000000002',
        shiftIndex: 1,
        openTime: '15:00:00',
        closeTime: '18:00:00',
        label: null,
      },
    ],
    createdAt: '2026-11-30T10:00:00Z',
    updatedAt: '2026-11-30T10:00:00Z',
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

function seedOperatingWorkspace(
  client: QueryClient,
  role: TenantRole,
  options?: {
    weeklySchedule?: WeeklyOperatingSchedule;
    exceptions?: OperatingScheduleException[];
  },
): void {
  const context = makeContext(role, TENANT_A);
  const workspaces: WorkspaceListResponse = {
    workspaces: [context],
  };

  client.setQueryData(workspacesQueryOptions(AUTH_USER.sub).queryKey, workspaces);
  client.setQueryData(tenantContextQueryOptions(AUTH_USER.sub, TENANT_A).queryKey, context);

  if (options?.weeklySchedule) {
    client.setQueryData(
      weeklyOperatingScheduleQueryOptions(AUTH_USER.sub, TENANT_A).queryKey,
      options.weeklySchedule,
    );
  }
  if (options?.exceptions) {
    client.setQueryData(
      operatingExceptionsQueryOptions(AUTH_USER.sub, TENANT_A, {}).queryKey,
      options.exceptions,
    );
  }
}

function renderOperatingRoute(client: QueryClient, initialEntry = `/workspaces/${TENANT_A}/operating-schedule`): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={createAuthValue()}>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<AppLayout />}>
              <Route
                path="/workspaces/:tenantId/operating-schedule"
                element={<OperatingSchedulePage />}
              />
            </Route>
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

describe('operating configuration UI & validation', () => {
  it('renders Operating Schedule sidebar link and full editable schedule for OWNER and ADMIN', () => {
    for (const role of ['OWNER', 'ADMIN'] as const) {
      const client = createSettledClient();
      seedOperatingWorkspace(client, role, {
        weeklySchedule: SAMPLE_WEEKLY_SCHEDULE,
        exceptions: SAMPLE_EXCEPTIONS,
      });

      const html = renderOperatingRoute(client);
      assert.match(html, new RegExp(`href="/workspaces/${TENANT_A}/operating-schedule"`));
      assert.match(html, /Operating Schedule/);
      assert.match(html, /Glow Studio/);
      assert.match(html, /Timezone: Asia\/Kolkata/);
      assert.match(html, new RegExp(`href="/workspaces/${TENANT_A}/settings"`));

      for (const day of DAYS_OF_WEEK) {
        assert.match(html, new RegExp(DAY_OF_WEEK_LABELS[day]));
      }

      assert.match(html, /Morning Shift/);
      assert.match(html, /Afternoon Shift/);
      assert.match(html, /Save weekly schedule/);
      assert.match(html, /Add exception/);
      assert.match(html, /2026-12-25/);
      assert.match(html, /Christmas Day/);
      assert.match(html, /2026-12-31/);
      assert.match(html, /New Year Eve/);
      assert.match(html, /Short Day: 10:00 – 14:00/);
      assert.doesNotMatch(html, /Read-only access/);
    }
  });

  it('renders read-only schedule and hides mutation controls for MANAGER and STAFF', () => {
    for (const role of ['MANAGER', 'STAFF'] as const) {
      const client = createSettledClient();
      seedOperatingWorkspace(client, role, {
        weeklySchedule: SAMPLE_WEEKLY_SCHEDULE,
        exceptions: SAMPLE_EXCEPTIONS,
      });

      const html = renderOperatingRoute(client);
      assert.match(html, /Read-only access: only workspace owners and admins/);
      assert.match(html, /Morning Shift: 09:00 – 13:00/);
      assert.match(html, /Afternoon Shift: 13:00 – 18:00/);
      assert.match(html, /2026-12-25/);
      assert.match(html, /Christmas Day/);
      assert.doesNotMatch(html, /Save weekly schedule/);
      assert.doesNotMatch(html, /Add shift/);
      assert.doesNotMatch(html, /Add exception/);
      assert.doesNotMatch(html, />Edit</);
      assert.doesNotMatch(html, />Delete</);
    }
  });

  it('renders unconfigured schedule banner when no weekly schedule has been saved yet', () => {
    const client = createSettledClient();
    seedOperatingWorkspace(client, 'OWNER', {
      weeklySchedule: UNCONFIGURED_WEEKLY_SCHEDULE,
      exceptions: [],
    });

    const html = renderOperatingRoute(client);
    assert.match(html, /No weekly operating schedule has been saved yet/);
    assert.match(html, /No schedule exceptions have been added yet/);
  });

  it('renders loading state when weekly schedule query is pending', () => {
    const client = createSettledClient();
    seedOperatingWorkspace(client, 'OWNER');

    const html = renderOperatingRoute(client);
    assert.match(html, /Loading weekly operating schedule\.\.\./);
    assert.match(html, /Loading schedule exceptions\.\.\./);
  });

  it('validates weekly schedule forms according to backend MVP rules', () => {
    assert.equal(toTimeInputValue('09:00:00'), '09:00');
    assert.equal(toTimeInputValue('18:30'), '18:30');

    const validDays = toWeeklyFormValues(SAMPLE_WEEKLY_SCHEDULE);
    const okResult = validateWeeklyScheduleForm(validDays);
    assert.equal(okResult.valid, true);
    if (okResult.valid) {
      assert.equal(okResult.payload.days.length, 7);
      assert.equal(okResult.payload.days[0].shifts.length, 2);
      assert.equal(okResult.payload.days[0].shifts[0].openTime, '09:00');
      assert.equal(okResult.payload.days[0].shifts[1].openTime, '13:00');
    }

    // Working day with no shifts
    const noShiftsDays: DayFormValue[] = validDays.map((day) =>
      day.dayOfWeek === 'TUESDAY' ? { ...day, workingDay: true, shifts: [] } : day,
    );
    const noShiftResult = validateWeeklyScheduleForm(noShiftsDays);
    assert.equal(noShiftResult.valid, false);
    if (!noShiftResult.valid) {
      assert.match(noShiftResult.dayErrors.TUESDAY ?? '', /requires at least one shift/);
    }

    // Closed day containing shifts
    const closedWithShifts: DayFormValue[] = validDays.map((day) =>
      day.dayOfWeek === 'SUNDAY'
        ? { ...day, workingDay: false, shifts: [createEmptyShift()] }
        : day,
    );
    const closedResult = validateWeeklyScheduleForm(closedWithShifts);
    assert.equal(closedResult.valid, false);
    if (!closedResult.valid) {
      assert.match(closedResult.dayErrors.SUNDAY ?? '', /must not contain shifts/);
    }

    // Open >= Close
    const invertedHours: DayFormValue[] = validDays.map((day) =>
      day.dayOfWeek === 'WEDNESDAY'
        ? {
            ...day,
            workingDay: true,
            shifts: [{ label: '', openTime: '17:00', closeTime: '17:00' }],
          }
        : day,
    );
    const invertedResult = validateWeeklyScheduleForm(invertedHours);
    assert.equal(invertedResult.valid, false);
    if (!invertedResult.valid) {
      assert.match(
        invertedResult.dayErrors.WEDNESDAY ?? '',
        /Opening time must be earlier than closing time/,
      );
    }

    // Overlapping shifts
    const overlappingDays: DayFormValue[] = validDays.map((day) =>
      day.dayOfWeek === 'MONDAY'
        ? {
            ...day,
            workingDay: true,
            shifts: [
              { label: 'A', openTime: '09:00', closeTime: '14:00' },
              { label: 'B', openTime: '13:00', closeTime: '17:00' },
            ],
          }
        : day,
    );
    const overlapResult = validateWeeklyScheduleForm(overlappingDays);
    assert.equal(overlapResult.valid, false);
    if (!overlapResult.valid) {
      assert.match(overlapResult.dayErrors.MONDAY ?? '', /cannot overlap/);
    }

    // Over 10 shifts
    const tooManyShifts: DayFormValue[] = validDays.map((day) =>
      day.dayOfWeek === 'FRIDAY'
        ? {
            ...day,
            workingDay: true,
            shifts: Array.from({ length: 11 }, (_, idx) => ({
              label: '',
              openTime: `${String(idx + 8).padStart(2, '0')}:00`,
              closeTime: `${String(idx + 9).padStart(2, '0')}:00`,
            })),
          }
        : day,
    );
    const maxShiftsResult = validateWeeklyScheduleForm(tooManyShifts);
    assert.equal(maxShiftsResult.valid, false);
    if (!maxShiftsResult.valid) {
      assert.match(maxShiftsResult.dayErrors.FRIDAY ?? '', /Maximum 10 shifts/);
    }
  });

  it('validates schedule exception forms for CLOSED and MODIFIED_HOURS', () => {
    const closedValid = validateExceptionForm(toExceptionFormValues(SAMPLE_EXCEPTIONS[0]));
    assert.equal(closedValid.valid, true);
    if (closedValid.valid) {
      assert.equal(closedValid.payload.exceptionType, 'CLOSED');
      assert.equal(closedValid.payload.shifts.length, 0);
      assert.equal(closedValid.payload.reason, 'Christmas Day');
    }

    const modifiedValid = validateExceptionForm(toExceptionFormValues(SAMPLE_EXCEPTIONS[1]));
    assert.equal(modifiedValid.valid, true);
    if (modifiedValid.valid) {
      assert.equal(modifiedValid.payload.exceptionType, 'MODIFIED_HOURS');
      assert.equal(modifiedValid.payload.shifts.length, 2);
      assert.equal(modifiedValid.payload.shifts[0].openTime, '10:00');
    }

    const missingDate = validateExceptionForm({
      exceptionDate: '',
      exceptionType: 'CLOSED',
      reason: '',
      shifts: [],
    });
    assert.equal(missingDate.valid, false);

    const modifiedWithoutShift = validateExceptionForm({
      exceptionDate: '2026-12-31',
      exceptionType: 'MODIFIED_HOURS',
      reason: 'Short hours',
      shifts: [],
    });
    assert.equal(modifiedWithoutShift.valid, false);

    const closedWithShift = validateExceptionForm({
      exceptionDate: '2026-12-31',
      exceptionType: 'CLOSED',
      reason: '',
      shifts: [createEmptyShift()],
    });
    assert.equal(closedWithShift.valid, false);

    const overlappingExceptionShifts = validateExceptionForm({
      exceptionDate: '2026-12-31',
      exceptionType: 'MODIFIED_HOURS',
      reason: '',
      shifts: [
        { label: '', openTime: '10:00', closeTime: '13:00' },
        { label: '', openTime: '12:30', closeTime: '16:00' },
      ],
    });
    assert.equal(overlappingExceptionShifts.valid, false);
  });

  it('sends CSRF tokens on mutations, filters exceptions by date, and scopes caches by tenant and user', async () => {
    const recordedCalls: Array<{
      url: string;
      method: string;
      csrf: string | null;
      body: unknown;
    }> = [];

    (globalThis as { document?: { cookie: string } }).document = {
      cookie: 'XSRF-TOKEN=csrf-token-value',
    };

    globalThis.fetch = (async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';
      const headers = new Headers(init?.headers);
      const body = typeof init?.body === 'string' ? JSON.parse(init.body) : null;
      recordedCalls.push({
        url,
        method,
        csrf: headers.get('X-XSRF-TOKEN'),
        body,
      });

      if (url.endsWith(`/api/tenants/${TENANT_A}/operating-schedule`) && method === 'GET') {
        return new Response(JSON.stringify(SAMPLE_WEEKLY_SCHEDULE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith(`/api/tenants/${TENANT_A}/operating-schedule`) && method === 'PUT') {
        return new Response(JSON.stringify(SAMPLE_WEEKLY_SCHEDULE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.includes(`/api/tenants/${TENANT_A}/operating-schedule/exceptions?`) && method === 'GET') {
        return new Response(JSON.stringify([SAMPLE_EXCEPTIONS[0]]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.endsWith(`/api/tenants/${TENANT_A}/operating-schedule/exceptions`) && method === 'POST') {
        return new Response(JSON.stringify(SAMPLE_EXCEPTIONS[0]), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (
        url.endsWith(`/api/tenants/${TENANT_A}/operating-schedule/exceptions/${EXCEPTION_ID_1}`) &&
        method === 'PUT'
      ) {
        return new Response(JSON.stringify(SAMPLE_EXCEPTIONS[1]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (
        url.endsWith(`/api/tenants/${TENANT_A}/operating-schedule/exceptions/${EXCEPTION_ID_1}`) &&
        method === 'DELETE'
      ) {
        return new Response(null, { status: 204 });
      }

      return new Response(JSON.stringify({ message: 'Not found' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      });
    }) as typeof fetch;

    const weekly = await getWeeklyOperatingSchedule(TENANT_A);
    assert.equal(weekly.timezone, 'Asia/Kolkata');

    const validation = validateWeeklyScheduleForm(toWeeklyFormValues(SAMPLE_WEEKLY_SCHEDULE));
    assert.equal(validation.valid, true);
    if (validation.valid) {
      await replaceWeeklyOperatingSchedule(TENANT_A, validation.payload);
    }

    const filteredExceptions = await listOperatingScheduleExceptions(TENANT_A, {
      fromDate: '2026-12-01',
      toDate: '2026-12-31',
    });
    assert.equal(filteredExceptions.length, 1);

    await createOperatingScheduleException(TENANT_A, {
      exceptionDate: '2026-12-25',
      exceptionType: 'CLOSED',
      reason: 'Christmas Day',
      shifts: [],
    });

    await updateOperatingScheduleException(TENANT_A, EXCEPTION_ID_1, {
      exceptionDate: '2026-12-31',
      exceptionType: 'MODIFIED_HOURS',
      reason: 'New Year Eve',
      shifts: [{ label: 'Short Day', openTime: '10:00', closeTime: '14:00' }],
    });

    await deleteOperatingScheduleException(TENANT_A, EXCEPTION_ID_1);

    assert.equal(recordedCalls[1].method, 'PUT');
    assert.equal(recordedCalls[1].csrf, 'csrf-token-value');
    assert.match(recordedCalls[2].url, /fromDate=2026-12-01/);
    assert.match(recordedCalls[2].url, /toDate=2026-12-31/);
    assert.equal(recordedCalls[3].method, 'POST');
    assert.equal(recordedCalls[3].csrf, 'csrf-token-value');
    assert.equal(recordedCalls[4].method, 'PUT');
    assert.equal(recordedCalls[4].csrf, 'csrf-token-value');
    assert.equal(recordedCalls[5].method, 'DELETE');
    assert.equal(recordedCalls[5].csrf, 'csrf-token-value');

    // Tenant isolation of query keys and cache sync/invalidation
    const client = createSettledClient();
    syncWeeklyScheduleCache(client, AUTH_USER.sub, TENANT_A, SAMPLE_WEEKLY_SCHEDULE);
    assert.ok(client.getQueryData(operatingKeys.weekly(AUTH_USER.sub, TENANT_A)));
    assert.equal(client.getQueryData(operatingKeys.weekly(AUTH_USER.sub, TENANT_B)), undefined);
    assert.equal(client.getQueryData(operatingKeys.weekly('other-user', TENANT_A)), undefined);

    client.setQueryData(
      operatingExceptionsQueryOptions(AUTH_USER.sub, TENANT_A, { fromDate: '2026-12-01' }).queryKey,
      SAMPLE_EXCEPTIONS,
    );
    client.setQueryData(
      operatingExceptionsQueryOptions(AUTH_USER.sub, TENANT_B, {}).queryKey,
      SAMPLE_EXCEPTIONS,
    );

    invalidateOperatingExceptions(client, AUTH_USER.sub, TENANT_A);
    assert.equal(
      client.getQueryState(
        operatingExceptionsQueryOptions(AUTH_USER.sub, TENANT_A, { fromDate: '2026-12-01' })
          .queryKey,
      )?.isInvalidated,
      true,
    );
    assert.equal(
      client.getQueryState(
        operatingExceptionsQueryOptions(AUTH_USER.sub, TENANT_B, {}).queryKey,
      )?.isInvalidated,
      false,
    );
  });

  it('surfaces backend conflict, auth expiration, and permission errors cleanly', async () => {
    const client = createSettledClient();
    let refreshed = false;

    const conflictMessage = await handleOperatingMutationError(
      { status: 409, message: 'Operating schedule exception already exists for 2026-12-25' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => {
        refreshed = true;
        return AUTH_USER;
      },
      'Fallback error',
    );
    assert.match(conflictMessage, /2026-12-25/);
    assert.equal(refreshed, false);

    const unauthorizedMessage = await handleOperatingMutationError(
      { status: 401, message: 'Unauthorized' },
      client,
      AUTH_USER.sub,
      TENANT_A,
      async () => {
        refreshed = true;
        return null;
      },
      'Fallback error',
    );
    assert.match(unauthorizedMessage, /session has expired/i);
    assert.equal(refreshed, true);
  });
});
