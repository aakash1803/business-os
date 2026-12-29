import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface Plan {
  id: string;
  name: string | null;
  amount: number;
  features: string[];
  buttonLabel: string | null;
}

export interface Account {
  id: string;
  label: string;
  payeeName: string;
  upiId: string;
}

export interface PayPageSettings {
  accounts: Account[];
  plans: Plan[];
  employees: {
    membershipId: string;
    name: string;
    accountId: string | null;
    token: string | null;
  }[];
  changes: { description: string; by: string | null; at: string }[];
}

export interface PublicPayPage {
  businessName: string;
  payeeName: string;
  upiId: string;
  plans: Plan[];
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/pay-page`;

export const payKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['payPage', userSub ?? null, tenantId] as const,
};

export function payPageSettingsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
) {
  return queryOptions({
    queryKey: [...payKeys.all(userSub, tenantId), 'settings'] as const,
    queryFn: () => apiFetch<PayPageSettings>(base(tenantId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function myPayLinkQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: [...payKeys.all(userSub, tenantId), 'mine'] as const,
    queryFn: () =>
      apiFetch<{ token: string | null; accountName: string | null }>(`${base(tenantId)}/my-link`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function publicPayPageQueryOptions(token: string) {
  return queryOptions({
    queryKey: ['publicPayPage', token] as const,
    queryFn: () => apiFetch<PublicPayPage>(`/api/public/pay/${encodeURIComponent(token)}`),
    retry: shouldRetryQuery,
  });
}

/** Creates or changes something in the owner's setup. */
export function savePayPage(
  tenantId: string,
  path: string,
  method: 'POST' | 'PUT' | 'DELETE',
  body?: unknown,
): Promise<void> {
  return apiFetch<void>(`${base(tenantId)}${path}`, {
    method,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

/** The address an employee sends to a customer. */
export function payLink(token: string): string {
  const origin = typeof window === 'undefined' ? '' : window.location.origin;
  return `${origin}/pay/${token}`;
}

/** The address payment apps understand. */
export function upiLink(
  page: { payeeName: string; upiId: string; businessName: string },
  plan: { name: string | null; amount: number },
): string {
  const note = [page.businessName, plan.name].filter(Boolean).join(' - ');
  // The "@" of a UPI ID is left as it is; some apps do not decode it.
  const id = encodeURIComponent(page.upiId).replace('%40', '@');
  return (
    `upi://pay?pa=${id}&pn=${encodeURIComponent(page.payeeName)}` +
    `&am=${plan.amount.toFixed(2)}&cu=INR&tn=${encodeURIComponent(note)}`
  );
}
