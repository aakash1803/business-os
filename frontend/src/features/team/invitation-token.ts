const PENDING_INVITATION_STORAGE_KEY = 'business_os_pending_invitation_token';

function getSessionStorage(): Storage | null {
  try {
    if (typeof window !== 'undefined' && window.sessionStorage) {
      return window.sessionStorage;
    }
  } catch {
    // Ignore storage access denial in restricted environments.
  }
  return null;
}

export function buildInvitationAcceptUrl(baseUrl: string, rawToken: string): string {
  const cleanBaseUrl = baseUrl.trim().replace(/\/+$/, '');
  return `${cleanBaseUrl}/invitations/accept#token=${encodeURIComponent(rawToken)}`;
}

export function extractInvitationTokenFromHash(hash: string): string | null {
  if (!hash) {
    return null;
  }
  const rawFragment = hash.startsWith('#') ? hash.slice(1) : hash;
  if (!rawFragment) {
    return null;
  }

  const params = new URLSearchParams(rawFragment);
  const token = params.get('token')?.trim() ?? '';
  return token.length > 0 ? token : null;
}

export function storePendingInvitationToken(token: string): void {
  const trimmed = token.trim();
  if (!trimmed) {
    return;
  }
  const storage = getSessionStorage();
  try {
    storage?.setItem(PENDING_INVITATION_STORAGE_KEY, trimmed);
  } catch {
    // Ignore quota/storage errors cleanly.
  }
}

export function readPendingInvitationToken(): string | null {
  const storage = getSessionStorage();
  try {
    const value = storage?.getItem(PENDING_INVITATION_STORAGE_KEY)?.trim() ?? '';
    return value.length > 0 ? value : null;
  } catch {
    return null;
  }
}

export function clearPendingInvitationToken(): void {
  const storage = getSessionStorage();
  try {
    storage?.removeItem(PENDING_INVITATION_STORAGE_KEY);
  } catch {
    // Ignore storage removal errors cleanly.
  }
}

export function scrubUrlFragment(): void {
  if (typeof window === 'undefined' || !window.location.hash) {
    return;
  }
  try {
    const cleanUrl = `${window.location.pathname}${window.location.search}`;
    window.history.replaceState(null, '', cleanUrl);
  } catch {
    // Ignore history API restrictions in non-browser runtimes.
  }
}

export function resolveAndPreserveInvitationToken(): string | null {
  if (typeof window !== 'undefined') {
    const tokenFromHash = extractInvitationTokenFromHash(window.location.hash);
    if (tokenFromHash) {
      storePendingInvitationToken(tokenFromHash);
      scrubUrlFragment();
      return tokenFromHash;
    }
  }

  return readPendingInvitationToken();
}
