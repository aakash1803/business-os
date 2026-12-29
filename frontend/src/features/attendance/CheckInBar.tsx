import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import {
  formatClockTime,
  myAttendanceQueryOptions,
  recordAttendance,
} from '@/features/attendance/attendance-api';
import { leadKeys } from '@/features/leads/lead-api';
import { getErrorMessage } from '@/lib/errors';

/** An employee's check-in and check-out, at the top of every screen. */
export function CheckInBar({
  userSub,
  tenantId,
}: {
  userSub: string | undefined;
  tenantId: string;
}) {
  const queryClient = useQueryClient();
  const options = myAttendanceQueryOptions(userSub, tenantId);
  const query = useQuery(options);
  const record = useMutation({
    mutationFn: (action: 'check-in' | 'check-out') => recordAttendance(tenantId, action),
    onSuccess: (data) => {
      queryClient.setQueryData(options.queryKey, data);
      void queryClient.invalidateQueries({
        queryKey: ['attendance', userSub ?? null, tenantId, 'history'],
      });
      // Checking in hands out the day's leads.
      void queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) });
    },
    // Another tab or device may have recorded it first.
    onError: () => void query.refetch(),
  });

  if (!query.data) {
    return null;
  }
  const { checkInAt, checkOutAt, timezone } = query.data;
  const isWorking = Boolean(checkInAt) && !checkOutAt;

  return (
    <div className="flex flex-wrap items-center justify-end gap-3">
      {record.isError && (
        <span role="alert" className="text-sm text-destructive">
          {getErrorMessage(record.error, 'Unable to save. Please try again.')}
        </span>
      )}
      {checkInAt && (
        <span role="status" className="text-sm text-muted-foreground">
          Checked in at {formatClockTime(checkInAt, timezone)}
          {checkOutAt && ` · Checked out at ${formatClockTime(checkOutAt, timezone)}`}
        </span>
      )}
      <Button
        type="button"
        size="sm"
        variant={isWorking ? 'outline' : 'default'}
        disabled={record.isPending}
        onClick={() => record.mutate(isWorking ? 'check-out' : 'check-in')}
      >
        {isWorking ? 'Check out' : 'Check in'}
      </Button>
    </div>
  );
}
