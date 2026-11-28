import { Navigate, Outlet } from 'react-router-dom';
import { AlertCircle, Loader2, RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { getErrorMessage } from '@/lib/errors';

export function ProtectedRoute() {
  const { user, isLoading, error, refreshUser } = useAuth();

  if (isLoading) {
    return (
      <div className="min-h-screen bg-background text-foreground flex items-center justify-center px-4">
        <div
          role="status"
          aria-live="polite"
          className="flex flex-col items-center gap-3 text-center"
        >
          <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" aria-hidden="true" />
          <p className="text-sm text-muted-foreground">Loading workspace...</p>
        </div>
      </div>
    );
  }

  if (error !== null && error !== undefined) {
    return (
      <main className="min-h-screen bg-background text-foreground flex items-center justify-center px-4 py-8">
        <Card className="w-full max-w-md" role="alert">
          <CardHeader className="space-y-2">
            <div className="flex items-center gap-2 text-destructive">
              <AlertCircle className="h-5 w-5 shrink-0" aria-hidden="true" />
              <CardTitle className="text-lg">Unable to verify session</CardTitle>
            </div>
            <CardDescription>
              {getErrorMessage(error, 'An unexpected error occurred while verifying your session.')}
            </CardDescription>
          </CardHeader>
          <CardContent>
            <Button type="button" onClick={() => void refreshUser()}>
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry
            </Button>
          </CardContent>
        </Card>
      </main>
    );
  }

  if (user === null) {
    return <Navigate to="/login" replace />;
  }

  return <Outlet />;
}
