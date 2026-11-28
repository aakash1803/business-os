import { env } from '@/lib/env';
import type { ApiError } from '@/types/common';

const STATE_CHANGING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);
const XSRF_COOKIE_NAME = 'XSRF-TOKEN';
const XSRF_HEADER_NAME = 'X-XSRF-TOKEN';

function getCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) {
    return null;
  }

  const prefix = `${name}=`;
  for (const part of document.cookie.split(';')) {
    const cookie = part.trim();
    if (cookie.startsWith(prefix)) {
      const rawValue = cookie.slice(prefix.length);
      try {
        return decodeURIComponent(rawValue);
      } catch {
        return rawValue;
      }
    }
  }

  return null;
}

function isJsonBody(body: BodyInit | null | undefined): boolean {
  return typeof body === 'string';
}

async function extractErrorMessage(response: Response): Promise<string> {
  const fallback = response.statusText || `Request failed with status ${response.status}`;
  try {
    const text = await response.text();
    if (!text) {
      return fallback;
    }

    const contentType = response.headers.get('content-type') ?? '';
    if (contentType.includes('application/json') || contentType.includes('application/problem+json')) {
      const parsed = JSON.parse(text) as Record<string, unknown>;
      for (const key of ['detail', 'message', 'title', 'error']) {
        const value = parsed[key];
        if (typeof value === 'string' && value.trim().length > 0) {
          return value;
        }
      }
    }

    return text;
  } catch {
    return fallback;
  }
}

export async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const baseUrl = env.apiBaseUrl.replace(/\/+$/, '');
  const normalizedPath = path.startsWith('/') ? path : `/${path}`;
  const url = `${baseUrl}${normalizedPath}`;

  const method = (init?.method ?? 'GET').toUpperCase();
  const headers = new Headers(init?.headers);

  if (isJsonBody(init?.body) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }

  if (STATE_CHANGING_METHODS.has(method) && !headers.has(XSRF_HEADER_NAME)) {
    const xsrfToken = getCookie(XSRF_COOKIE_NAME);
    if (xsrfToken) {
      headers.set(XSRF_HEADER_NAME, xsrfToken);
    }
  }

  const response = await fetch(url, {
    ...init,
    method,
    headers,
    credentials: 'include',
  });

  if (!response.ok) {
    const error: ApiError = {
      status: response.status,
      message: await extractErrorMessage(response),
    };
    throw error;
  }

  if (response.status === 204 || response.status === 205) {
    return undefined as T;
  }

  const text = await response.text();
  if (!text) {
    return undefined as T;
  }

  return JSON.parse(text) as T;
}
