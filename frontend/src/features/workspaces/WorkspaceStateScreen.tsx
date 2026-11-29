import { AlertCircle, Loader2, RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { getErrorMessage } from '@/lib/errors';

interface WorkspaceLoadingStateProps {
  message?: string;
}

export function WorkspaceLoadingState({
  message = 'Loading your workspaces...',
}: WorkspaceLoadingStateProps) {
  return (
    <div
      role="status"
      aria-live="polite"
      className="flex min-h-[50vh] flex-col items-center justify-center gap-3 px-4 text-center"
    >
      <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" aria-hidden="true" />
      <p className="text-sm text-muted-foreground">{message}</p>
    </div>
  );
}

interface WorkspaceErrorStateProps {
  error: unknown;
  onRetry: () => void | Promise<void>;
  title?: string;
}

export function WorkspaceErrorState({
  error,
  onRetry,
  title = 'Unable to load workspaces',
}: WorkspaceErrorStateProps) {
  function handleRetryClick() {
    void Promise.resolve(onRetry()).catch(() => undefined);
  }

  return (
    <div className="flex min-h-[50vh] items-center justify-center px-4">
      <Card className="w-full max-w-md" role="alert">
        <CardHeader className="space-y-2">
          <div className="flex items-center gap-2 text-destructive">
            <AlertCircle className="h-5 w-5 shrink-0" aria-hidden="true" />
            <CardTitle className="text-lg">{title}</CardTitle>
          </div>
          <CardDescription>
            {getErrorMessage(
              error,
              'An unexpected error occurred while loading your workspaces. Please try again.',
            )}
          </CardDescription>
        </CardHeader>
        <CardContent>
          <Button type="button" onClick={handleRetryClick}>
            <RefreshCw className="h-4 w-4" aria-hidden="true" />
            Retry
          </Button>
        </CardContent>
      </Card>
    </div>
  );
}
