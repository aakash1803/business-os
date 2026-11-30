const DEFAULT_LOCAL_FRONTEND_URL = 'http://localhost:5173';

function normalizeBaseUrl(url: string): string {
  return url.trim().replace(/\/+$/, '');
}

export function resolveFrontendBaseUrl(
  configuredUrl?: string,
  currentOrigin?: string,
): string {
  const configured = configuredUrl ? normalizeBaseUrl(configuredUrl) : '';
  if (configured.length > 0) {
    return configured;
  }

  const origin = currentOrigin ? normalizeBaseUrl(currentOrigin) : '';
  if (origin.length > 0) {
    try {
      const parsed = new URL(origin);
      // Local Vite dev server runs over HTTP; prevent accidental HTTPS localhost upgrade (e.g. HSTS).
      if (
        (parsed.hostname === 'localhost' || parsed.hostname === '127.0.0.1') &&
        parsed.protocol === 'https:'
      ) {
        parsed.protocol = 'http:';
        return parsed.origin;
      }
      return origin;
    } catch {
      return origin;
    }
  }

  return DEFAULT_LOCAL_FRONTEND_URL;
}

export const env = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080',
  frontendBaseUrl: resolveFrontendBaseUrl(
    import.meta.env.VITE_FRONTEND_BASE_URL,
    typeof window !== 'undefined' ? window.location.origin : undefined,
  ),
} as const;
