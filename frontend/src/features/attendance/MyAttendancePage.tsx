import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Navigate, useParams } from 'react-router-dom';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  formatClockTime,
  myAttendanceHistoryQueryOptions,
} from '@/features/attendance/attendance-api';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { getErrorMessage } from '@/lib/errors';

/** An employee's own check-ins and check-outs, a month at a time. */
export function MyAttendancePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading your attendance..."
      errorTitle="Unable to load your attendance"
    >
      {(context, { userSub }) =>
        context.role === 'OWNER' ? (
          <Navigate to={`/workspaces/${context.tenantId}/attendance`} replace />
        ) : (
          <History key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

function History({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [month, setMonth] = useState('');
  const query = useQuery(myAttendanceHistoryQueryOptions(userSub, tenantId, month));
  const history = query.data;

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1.5">
          <CardTitle className="text-lg">My attendance</CardTitle>
          <CardDescription>
            {history
              ? `Days attended: ${history.days.length}`
              : 'Your check-in and check-out history'}
          </CardDescription>
        </div>
        <label className="flex items-center gap-2 text-sm">
          Month
          <input
            type="month"
            value={month || history?.month || ''}
            max={history?.currentMonth}
            onChange={(event) => setMonth(event.target.value)}
            className="h-9 rounded-md border border-input bg-background px-3 text-sm"
          />
        </label>
      </CardHeader>
      <CardContent>
        {query.isError ? (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(query.error, 'Unable to load your attendance.')}
          </p>
        ) : !history ? (
          <p role="status" className="text-sm text-muted-foreground">
            Loading your attendance...
          </p>
        ) : history.days.length === 0 ? (
          <p className="text-sm text-muted-foreground">No attendance recorded for this month.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b text-muted-foreground">
                <tr>
                  <th className="py-2 pr-4 font-medium">Date</th>
                  <th className="py-2 pr-4 font-medium">Checked in</th>
                  <th className="py-2 font-medium">Checked out</th>
                </tr>
              </thead>
              <tbody className="divide-y">
                {history.days.map((day) => (
                  <tr key={day.date} className="align-top">
                    <td className="whitespace-nowrap py-3 pr-4 font-medium">
                      {new Date(`${day.date}T00:00:00Z`).toLocaleDateString('en-IN', {
                        weekday: 'short',
                        day: 'numeric',
                        month: 'short',
                        timeZone: 'UTC',
                      })}
                    </td>
                    <td className="whitespace-nowrap py-3 pr-4">
                      {day.sessions.map((session) => (
                        <span key={session.checkInAt} className="block">
                          {formatClockTime(session.checkInAt, history.timezone)}
                        </span>
                      ))}
                    </td>
                    <td className="whitespace-nowrap py-3">
                      {day.sessions.map((session) => (
                        <span key={session.checkInAt} className="block">
                          {session.checkOutAt
                            ? formatClockTime(session.checkOutAt, history.timezone)
                            : '—'}
                        </span>
                      ))}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </CardContent>
    </Card>
  );
}
