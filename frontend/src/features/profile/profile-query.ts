import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { getMyProfile } from '@/services/workspace-service';

export function myProfileQueryOptions(userSub: string | null | undefined, tenantId?: string) {
  return queryOptions({
    queryKey: ['my-profile', userSub ?? null, tenantId ?? null] as const,
    queryFn: () => getMyProfile(tenantId ?? ''),
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}
