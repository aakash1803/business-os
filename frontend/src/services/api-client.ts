import { env } from '@/lib/env';
import type { ApiError } from '@/types/common';

export async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const url = `${env.apiBaseUrl}${path.startsWith('/') ? path : `/${path}`}`;
  const response = await fetch(url, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...init?.headers,
    },
  });

  if (!response.ok) {
    const error: ApiError = {
      status: response.status,
      message: response.statusText || 'Request failed',
    };
    throw error;
  }

  return (await response.json()) as T;
}
