import { Navigate } from 'react-router-dom';
import { AlertCircle, ArrowRight, Layers, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { getErrorMessage } from '@/lib/errors';

export function LoginPage() {
  const { isLoading, isAuthenticated, error, login, refreshUser } = useAuth();

  if (isLoading) {
    return (
      <main className="min-h-screen bg-background text-foreground flex items-center justify-center px-4 py-8">
        <div
          role="status"
          aria-live="polite"
          className="flex flex-col items-center gap-3 text-center"
        >
          <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" aria-hidden="true" />
          <p className="text-sm text-muted-foreground">Checking your session...</p>
        </div>
      </main>
    );
  }

  if (isAuthenticated) {
    return <Navigate to="/" replace />;
  }

  return (
    <main className="min-h-screen bg-background text-foreground flex items-center justify-center px-4 py-8">
      <Card className="w-full max-w-md">
        <CardHeader className="space-y-4 text-center">
          <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-xl bg-primary text-primary-foreground">
            <Layers className="h-5 w-5" aria-hidden="true" />
          </div>
          <div className="space-y-1.5">
            <h1 className="text-2xl font-semibold leading-none tracking-tight">Business OS</h1>
            <CardDescription className="text-sm">
              Your business, organized in one place.
            </CardDescription>
          </div>
        </CardHeader>

        <CardContent className="space-y-4">
          {error !== null && (
            <div
              role="alert"
              className="flex flex-col gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-left text-sm"
            >
              <div className="flex items-start gap-2 text-destructive">
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{getErrorMessage(error, 'Unable to reach the authentication service.')}</span>
              </div>
              <Button
                type="button"
                variant="outline"
                size="sm"
                className="self-start"
                onClick={() => void refreshUser()}
              >
                Retry session check
              </Button>
            </div>
          )}

          <Button type="button" size="lg" className="w-full" onClick={login}>
            Continue with Cognito
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </Button>
        </CardContent>
      </Card>
    </main>
  );
}
