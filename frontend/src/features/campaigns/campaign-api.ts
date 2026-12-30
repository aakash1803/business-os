import { queryOptions } from '@tanstack/react-query';
import type { ServiceType } from '@/features/sales/sales-api';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export const CAMPAIGN_STATUSES = ['PLANNED', 'RUNNING', 'PAUSED', 'COMPLETED'] as const;
export type CampaignStatus = (typeof CAMPAIGN_STATUSES)[number];

export const statusLabel = (status: CampaignStatus | null) =>
  status ? status.charAt(0) + status.slice(1).toLowerCase() : 'Not started';

export interface CampaignRow {
  stepId: string;
  title: string;
  plan: string;
  client: string;
  phone: string;
  budget: number | null;
  assignee: string | null;
  date: string | null;
  status: CampaignStatus | null;
  spent: number | null;
  updatedAt: string | null;
}

export interface Campaign {
  summary: CampaignRow;
  instructions: string | null;
  canUpdate: boolean;
  materials: {
    title: string;
    type: ServiceType;
    content: string | null;
    fileName: string | null;
    fileSize: number | null;
  }[];
  entries: {
    status: CampaignStatus;
    spent: number | null;
    results: string | null;
    feedback: string | null;
    at: string;
    by: string | null;
  }[];
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}/campaigns`;

export const campaignKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['campaigns', userSub ?? null, tenantId] as const,
};

function query<T>(
  userSub: string | null | undefined,
  tenantId: string,
  path: string,
) {
  return queryOptions({
    queryKey: [...campaignKeys.all(userSub, tenantId), path] as const,
    queryFn: () => apiFetch<T>(`${base(tenantId)}${path}`),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export const allCampaignsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<CampaignRow[]>(userSub, tenantId, '');
export const myCampaignsQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<CampaignRow[]>(userSub, tenantId, '/mine');
export const campaignQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  stepId: string,
) => query<Campaign>(userSub, tenantId, `/${encodeURIComponent(stepId)}`);

export const addEntry = (
  tenantId: string,
  stepId: string,
  entry: {
    status: CampaignStatus;
    spent: number | null;
    results: string;
    feedback: string;
  },
) =>
  apiFetch<void>(`${base(tenantId)}/${encodeURIComponent(stepId)}/entries`, {
    method: 'POST',
    body: JSON.stringify(entry),
  });
