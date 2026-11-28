import { env } from '@/lib/env';
import { apiFetch } from '@/services/api-client';
import type { AuthUser, LogoutResponse } from '@/types/auth';
import type { ApiError } from '@/types/common';

function isApiError(error: unknown): error is ApiError {
  return (
    typeof error === 'object' &&
    error !== null &&
    'status' in error &&
    typeof (error as { status: unknown }).status === 'number' &&
    'message' in error &&
    typeof (error as { message: unknown }).message === 'string'
  );
}

export function login(): void {
  const baseUrl = env.apiBaseUrl.replace(/\/+$/, '');
  window.location.assign(`${baseUrl}/oauth2/authorization/cognito`);
}

export async function getCurrentUser(): Promise<AuthUser | null> {
  try {
    return await apiFetch<AuthUser>('/api/auth/me');
  } catch (error: unknown) {
    if (isApiError(error) && error.status === 401) {
      return null;
    }
    throw error;
  }
}

export async function initializeAuth(): Promise<AuthUser | null> {
  await apiFetch<void>('/api/auth/csrf');
  return getCurrentUser();
}

export async function logout(): Promise<void> {
  const { logoutUrl } = await apiFetch<LogoutResponse>('/api/auth/logout', {
    method: 'POST',
  });
  window.location.assign(logoutUrl);
}
