import { env } from '@/lib/env';
import { apiFetch } from '@/services/api-client';
import type { MyTraining, NewTrainingItem, PersonTraining, RoleTraining } from '@/types/training';

function base(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}/training`;
}

function itemPath(tenantId: string, itemId: string): string {
  return `${base(tenantId)}/items/${encodeURIComponent(itemId)}`;
}

export function getTrainingItems(tenantId: string): Promise<RoleTraining[]> {
  return apiFetch<RoleTraining[]>(`${base(tenantId)}/items`);
}

export function addTrainingItem(tenantId: string, item: NewTrainingItem): Promise<void> {
  const body = new FormData();
  body.append('roleId', item.roleId);
  body.append('title', item.title);
  body.append('required', String(item.required));
  if (item.file) {
    body.append('file', item.file);
  } else {
    body.append('url', item.url ?? '');
  }
  return apiFetch<void>(`${base(tenantId)}/items`, { method: 'POST', body });
}

export function changeTrainingItem(
  tenantId: string,
  itemId: string,
  change: { title: string; required: boolean },
): Promise<void> {
  return apiFetch<void>(itemPath(tenantId, itemId), {
    method: 'PUT',
    body: JSON.stringify(change),
  });
}

export function moveTrainingItem(tenantId: string, itemId: string, up: boolean): Promise<void> {
  return apiFetch<void>(`${itemPath(tenantId, itemId)}/move`, {
    method: 'POST',
    body: JSON.stringify({ up }),
  });
}

export function deleteTrainingItem(tenantId: string, itemId: string): Promise<void> {
  return apiFetch<void>(itemPath(tenantId, itemId), { method: 'DELETE' });
}

export function getMyTraining(tenantId: string): Promise<MyTraining> {
  return apiFetch<MyTraining>(`${base(tenantId)}/mine`);
}

export function markTrainingDone(tenantId: string, itemId: string): Promise<void> {
  return apiFetch<void>(`${itemPath(tenantId, itemId)}/done`, { method: 'POST' });
}

export function getTrainingProgress(tenantId: string): Promise<PersonTraining[]> {
  return apiFetch<PersonTraining[]>(`${base(tenantId)}/progress`);
}

export function trainingFileUrl(tenantId: string, itemId: string): string {
  return `${env.apiBaseUrl.replace(/\/+$/, '')}${itemPath(tenantId, itemId)}/file`;
}
