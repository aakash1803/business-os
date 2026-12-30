import { env } from '@/lib/env';
import { apiFetch } from '@/services/api-client';
import type { MemberDocuments, OnboardingStatus } from '@/types/workspace';

function base(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}`;
}

function upload(path: string, file: File): Promise<void> {
  const body = new FormData();
  body.append('file', file);
  return apiFetch<void>(path, { method: 'POST', body });
}

/** The address of a document, for a link the browser opens itself. */
function fileUrl(path: string): string {
  return `${env.apiBaseUrl.replace(/\/+$/, '')}${path}`;
}

export function getOnboardingStatus(tenantId: string): Promise<OnboardingStatus> {
  return apiFetch<OnboardingStatus>(`${base(tenantId)}/onboarding`);
}

export function uploadAadhaar(tenantId: string, file: File): Promise<void> {
  return upload(`${base(tenantId)}/onboarding/aadhaar`, file);
}

export function signNda(tenantId: string, versionId: string, typedName: string): Promise<void> {
  return apiFetch<void>(`${base(tenantId)}/onboarding/nda`, {
    method: 'POST',
    body: JSON.stringify({ versionId, typedName }),
  });
}

export function uploadNda(tenantId: string, file: File): Promise<void> {
  return upload(`${base(tenantId)}/nda`, file);
}

export function getMemberDocuments(
  tenantId: string,
  membershipId: string,
): Promise<MemberDocuments> {
  return apiFetch<MemberDocuments>(
    `${base(tenantId)}/members/${encodeURIComponent(membershipId)}/documents`,
  );
}

export function ndaFileUrl(tenantId: string): string {
  return fileUrl(`${base(tenantId)}/nda/file`);
}

export function aadhaarFileUrl(tenantId: string, membershipId: string): string {
  return fileUrl(`${base(tenantId)}/members/${encodeURIComponent(membershipId)}/aadhaar`);
}
