import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Loader2, RefreshCw, Tag, X } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { handleCustomerMutationError } from '@/features/customers/customer-form';
import {
  customerAssignedTagsQueryOptions,
  invalidateCustomerAssignedTags,
  tenantTagsQueryOptions,
} from '@/features/customers/customer-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { assignCustomerTag, removeCustomerTag } from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';

interface CustomerTagsSectionProps {
  tenantId: string;
  customerId: string;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

export function CustomerTagsSection({
  tenantId,
  customerId,
  userSub,
  refreshUser,
}: CustomerTagsSectionProps) {
  const queryClient = useQueryClient();
  const assignedQuery = useQuery(customerAssignedTagsQueryOptions(userSub, tenantId, customerId));
  const catalogQuery = useQuery(tenantTagsQueryOptions(userSub, tenantId));

  const [selectedTagId, setSelectedTagId] = useState('');
  const [actionError, setActionError] = useState<string | null>(null);

  const assignMutation = useMutation({
    mutationFn: (tagId: string) => assignCustomerTag(tenantId, customerId, { tagId }),
    onSuccess: () => {
      invalidateCustomerAssignedTags(queryClient, userSub, tenantId, customerId);
      setSelectedTagId('');
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to assign tag.',
      ).then(setActionError);
    },
  });

  const removeMutation = useMutation({
    mutationFn: (tagId: string) => removeCustomerTag(tenantId, customerId, tagId),
    onSuccess: () => {
      invalidateCustomerAssignedTags(queryClient, userSub, tenantId, customerId);
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to remove tag.',
      ).then(setActionError);
    },
  });

  const assignedTags = assignedQuery.data ?? [];
  const assignedIds = new Set(assignedTags.map((tag) => tag.id));
  const availableTags = (catalogQuery.data ?? []).filter((tag) => !assignedIds.has(tag.id));
  const isMutating = assignMutation.isPending || removeMutation.isPending;

  function handleAssign(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedTagId || isMutating) {
      return;
    }
    setActionError(null);
    assignMutation.mutate(selectedTagId);
  }

  const isLoading = assignedQuery.isPending || (assignedQuery.isError && assignedQuery.isFetching);

  return (
    <Card>
      <CardHeader className="space-y-1">
        <div className="flex items-center gap-2">
          <Tag className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          <CardTitle className="text-lg">Tags</CardTitle>
        </div>
        <CardDescription>Categorize this customer using shared workspace tags.</CardDescription>
      </CardHeader>

      <CardContent className="space-y-4">
        {actionError !== null && (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            <span>{actionError}</span>
          </div>
        )}

        {isLoading ? (
          <div role="status" className="flex items-center gap-2 py-2 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading assigned tags...</span>
          </div>
        ) : assignedQuery.isError || assignedQuery.data === undefined ? (
          <div role="alert" className="space-y-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
            <p className="text-destructive">
              {getErrorMessage(assignedQuery.error, 'Unable to load customer tags.')}
            </p>
            <Button
              type="button"
              size="sm"
              variant="outline"
              onClick={() =>
                void retryWorkspaceQuery(
                  assignedQuery.error,
                  () => assignedQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
              Retry tags
            </Button>
          </div>
        ) : (
          <>
            {assignedTags.length === 0 ? (
              <p className="text-sm text-muted-foreground">No tags assigned to this customer yet.</p>
            ) : (
              <div className="flex flex-wrap gap-2">
                {assignedTags.map((tag) => (
                  <span
                    key={tag.id}
                    className="inline-flex items-center gap-1.5 rounded-md border bg-secondary/50 px-2.5 py-1 text-xs font-medium"
                  >
                    {tag.color && (
                      <span
                        className="h-2 w-2 rounded-full border"
                        style={{ backgroundColor: tag.color }}
                        aria-hidden="true"
                      />
                    )}
                    <span>{tag.name}</span>
                    <button
                      type="button"
                      aria-label={`Remove tag ${tag.name}`}
                      disabled={isMutating}
                      onClick={() => removeMutation.mutate(tag.id)}
                      className="rounded p-0.5 text-muted-foreground hover:text-foreground disabled:opacity-50"
                    >
                      <X className="h-3 w-3" aria-hidden="true" />
                    </button>
                  </span>
                ))}
              </div>
            )}

            {catalogQuery.data !== undefined && (
              <form onSubmit={handleAssign} className="flex flex-wrap items-center gap-2 pt-1">
                <select
                  aria-label="Select tag to assign"
                  value={selectedTagId}
                  disabled={isMutating || availableTags.length === 0}
                  onChange={(event) => setSelectedTagId(event.target.value)}
                  className="h-9 min-w-[200px] rounded-md border border-input bg-background px-3 text-sm disabled:opacity-50"
                >
                  <option value="">
                    {availableTags.length === 0
                      ? 'All workspace tags assigned'
                      : 'Choose a tag to assign...'}
                  </option>
                  {availableTags.map((tag) => (
                    <option key={tag.id} value={tag.id}>
                      {tag.name}
                    </option>
                  ))}
                </select>
                <Button
                  type="submit"
                  size="sm"
                  variant="outline"
                  disabled={!selectedTagId || isMutating}
                >
                  {assignMutation.isPending && (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
                  )}
                  Assign tag
                </Button>
              </form>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}
