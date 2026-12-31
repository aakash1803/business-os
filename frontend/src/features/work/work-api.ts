import { queryOptions } from '@tanstack/react-query';
import type { ServiceType } from '@/features/sales/sales-api';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export interface Version {
  id: string;
  number: number;
  content: string | null;
  fileName: string | null;
  fileSize: number | null;
  at: string;
  by: string | null;
  approved: boolean;
}

export interface WorkStep {
  id: string;
  title: string;
  instructions: string | null;
  type: ServiceType;
  prompt: string | null;
  editable: boolean;
  completedAt: string | null;
  completedBy: string | null;
  versions: Version[];
}

export interface ClientWork {
  leadId: string;
  name: string;
  phone: string;
  started: boolean;
  canStart: boolean;
  paid: boolean;
  businessDetails: string | null;
  language: string;
  steps: WorkStep[];
  canPay: boolean;
  payment: {
    id: string;
    status: 'REPORTED' | 'CONFIRMED' | 'REJECTED';
    amount: number;
    planName: string | null;
    reference: string | null;
    at: string;
    rejectReason: string | null;
  } | null;
}

export interface MyClientWork {
  leadId: string;
  name: string;
  phone: string;
  paid: boolean;
  done: number;
  total: number;
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/client-work`;
const lead = (tenantId: string, leadId: string) =>
  `${base(tenantId)}/leads/${encodeURIComponent(leadId)}`;
const step = (tenantId: string, stepId: string) =>
  `${base(tenantId)}/steps/${encodeURIComponent(stepId)}`;
const send = (path: string, method: string, body?: unknown) =>
  apiFetch<void>(path, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });

export const workKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['clientWork', userSub ?? null, tenantId] as const,
};

export const clientWorkQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  leadId: string,
) =>
  queryOptions({
    queryKey: [...workKeys.all(userSub, tenantId), leadId] as const,
    queryFn: () => apiFetch<ClientWork>(lead(tenantId, leadId)),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

export const myClientWorkQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  queryOptions({
    queryKey: [...workKeys.all(userSub, tenantId), 'mine'] as const,
    queryFn: () => apiFetch<MyClientWork[]>(`${base(tenantId)}/mine`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });

export const startClientWork = (tenantId: string, leadId: string) =>
  send(lead(tenantId, leadId), 'POST');
export const saveDetails = (
  tenantId: string,
  leadId: string,
  details: { businessDetails: string; language: string },
) => send(`${lead(tenantId, leadId)}/details`, 'PUT', details);
export const addVersion = (
  tenantId: string,
  stepId: string,
  version: { content?: string; fileName?: string; fileSize?: number },
) => send(`${step(tenantId, stepId)}/versions`, 'POST', version);
export const approveVersion = (tenantId: string, stepId: string, versionId: string) =>
  send(`${step(tenantId, stepId)}/versions/${encodeURIComponent(versionId)}/approve`, 'POST');
export const markStepDone = (tenantId: string, stepId: string) =>
  send(`${step(tenantId, stepId)}/done`, 'POST');

/** Puts what is known into a prompt's placeholders. */
export function fillPrompt(
  prompt: string,
  values: { businessDetails: string; language: string; approvedText: string },
): string {
  return prompt
    .split('{business_details}')
    .join(values.businessDetails)
    .split('{language}')
    .join(values.language)
    .split('{approved_text}')
    .join(values.approvedText);
}
