import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { getMemberDocuments, getOnboardingStatus } from '@/services/onboarding-service';

export function onboardingStatusQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
) {
  return queryOptions({
    queryKey: ['onboarding', userSub ?? null, tenantId] as const,
    queryFn: () => getOnboardingStatus(tenantId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function memberDocumentsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  membershipId: string,
) {
  return queryOptions({
    queryKey: ['onboarding', userSub ?? null, tenantId, 'documents', membershipId] as const,
    queryFn: () => getMemberDocuments(tenantId, membershipId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}
