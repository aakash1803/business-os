import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { payKeys, payPageSettingsQueryOptions, savePayPage } from '@/features/paypage/paypage-api';
import { salesKeys } from '@/features/sales/sales-api';

export type Save = (
  path: string,
  method: 'POST' | 'PUT' | 'DELETE',
  body?: unknown,
) => Promise<boolean>;

/** The owner's plans and accounts, and how to change them. */
export function usePaySettings(tenantId: string, userSub: string | undefined) {
  const queryClient = useQueryClient();
  const query = useQuery(payPageSettingsQueryOptions(userSub, tenantId));
  const change = useMutation({
    mutationFn: (args: Parameters<Save>) => savePayPage(tenantId, ...args),
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: payKeys.all(userSub, tenantId) }),
        queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) }),
      ]),
  });
  const save: Save = (...args) =>
    change.mutateAsync(args).then(
      () => true,
      () => false,
    );
  return { data: query.data, error: query.error ?? change.error, busy: change.isPending, save };
}
