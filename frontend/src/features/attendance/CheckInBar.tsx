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

  // Not working, whether not yet in or already out: a banner that is hard to miss.
  return (
    <div
      className={
        isWorking
          ? 'flex flex-wrap items-center justify-end gap-3'
          : 'flex flex-wrap items-center justify-between gap-3 rounded-xl bg-blue-600 px-5 py-4 text-white'
      }
    >
      {!isWorking && <p className="text-lg font-bold">You have not checked in</p>}
      <div className="flex flex-wrap items-center gap-3">
        {record.isError && (
          <span
            role="alert"
            className={isWorking ? 'text-sm text-destructive' : 'text-sm font-semibold'}
          >
            {getErrorMessage(record.error, 'Unable to save. Please try again.')}
          </span>
        )}
        {checkInAt && (
          <span
            role="status"
            className={isWorking ? 'text-sm text-muted-foreground' : 'text-sm text-blue-50'}
          >
            Checked in at {formatClockTime(checkInAt, timezone)}
            {checkOutAt && ` · Checked out at ${formatClockTime(checkOutAt, timezone)}`}
          </span>
        )}
        <Button
          type="button"
          size="sm"
          variant={isWorking ? 'outline' : 'default'}
          className={isWorking ? undefined : 'bg-white text-blue-700 hover:bg-blue-50'}
          disabled={record.isPending}
          onClick={() => record.mutate(isWorking ? 'check-out' : 'check-in')}
        >
          {isWorking ? 'Check out' : 'Check in'}
        </Button>
      </div>
    </div>
  );
}
