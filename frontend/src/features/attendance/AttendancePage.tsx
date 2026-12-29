import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Navigate, useParams } from 'react-router-dom';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  dailyAttendanceQueryOptions,
  formatClockTime,
} from '@/features/attendance/attendance-api';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { getErrorMessage } from '@/lib/errors';

/** The owner's day-by-day view of who checked in and out. */
export function AttendancePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading attendance..."
      errorTitle="Unable to load attendance"
    >
      {(context, { userSub }) =>
        context.role === 'OWNER' ? (
          <DayView key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
        ) : (
          <Navigate to={`/workspaces/${context.tenantId}`} replace />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

function DayView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [date, setDate] = useState('');
  const query = useQuery({
    ...dailyAttendanceQueryOptions(userSub, tenantId, date),
    // Keeps today's view current while people arrive and leave.
    refetchInterval: 60_000,
  });
  const day = query.data;
  const present = day?.entries.filter((entry) => entry.sessions.length > 0).length ?? 0;

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1.5">
          <CardTitle className="text-lg">Attendance</CardTitle>
          <CardDescription>
            {day ? `${present} of ${day.entries.length} checked in` : 'Daily check-in and check-out'}
          </CardDescription>
        </div>
        <label className="flex items-center gap-2 text-sm">
          Date
          <input
            type="date"
            value={date || day?.date || ''}
            max={day?.today}
            onChange={(event) => setDate(event.target.value)}
            className="h-9 rounded-md border border-input bg-background px-3 text-sm"
          />
        </label>
      </CardHeader>
      <CardContent>
        {query.isError ? (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(query.error, 'Unable to load attendance.')}
          </p>
        ) : !day ? (
          <p role="status" className="text-sm text-muted-foreground">
            Loading attendance...
          </p>
        ) : day.entries.length === 0 ? (
          <p className="text-sm text-muted-foreground">No staff for this date.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b text-muted-foreground">
                <tr>
                  <th className="py-2 pr-4 font-medium">Staff</th>
                  <th className="py-2 pr-4 font-medium">Checked in</th>
                  <th className="py-2 pr-4 font-medium">Checked out</th>
                  <th className="py-2 font-medium">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {day.entries.map((entry) => {
                  const latest = entry.sessions.at(-1);
                  const time = (value: string | null) =>
                    value ? formatClockTime(value, day.timezone) : '—';
                  return (
                    <tr key={entry.membershipId} className="align-top">
                      <td className="py-3 pr-4">
                        <span className="block font-medium">{entry.name}</span>
                        <span className="block text-xs text-muted-foreground">{entry.email}</span>
                      </td>
                      <td className="whitespace-nowrap py-3 pr-4">
                        {latest
                          ? entry.sessions.map((session) => (
                              <span key={session.checkInAt} className="block">
                                {time(session.checkInAt)}
                              </span>
                            ))
                          : '—'}
                      </td>
                      <td className="whitespace-nowrap py-3 pr-4">
                        {latest
                          ? entry.sessions.map((session) => (
                              <span key={session.checkInAt} className="block">
                                {time(session.checkOutAt)}
                              </span>
                            ))
                          : '—'}
                      </td>
                      <td className="whitespace-nowrap py-3">
                        {!latest ? 'Not checked in' : latest.checkOutAt ? 'Checked out' : 'Checked in'}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </CardContent>
    </Card>
  );
}
