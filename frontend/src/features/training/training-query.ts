import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { getMyTraining, getTrainingItems, getTrainingProgress } from '@/services/training-service';

export const trainingKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['training', userSub ?? null, tenantId] as const,
};

export function myTrainingQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: [...trainingKeys.all(userSub, tenantId), 'mine'] as const,
    queryFn: () => getMyTraining(tenantId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function trainingItemsQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: [...trainingKeys.all(userSub, tenantId), 'items'] as const,
    queryFn: () => getTrainingItems(tenantId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function trainingProgressQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
) {
  return queryOptions({
    queryKey: [...trainingKeys.all(userSub, tenantId), 'progress'] as const,
    queryFn: () => getTrainingProgress(tenantId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}
