import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Loader2, Lock, Pencil, Plus, RefreshCw, Tag, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { handleCustomerMutationError, toTagFormValues, validateTagForm, type TagFormErrors, type TagFormValues } from '@/features/customers/customer-form';
import { invalidateTenantTags, tenantTagsQueryOptions } from '@/features/customers/customer-query';
import { canManageCustomerTags } from '@/features/customers/customer-state';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import {
  createCustomerTag,
  deleteCustomerTag,
  updateCustomerTag,
} from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';
import type { CustomerTag } from '@/types/customer';
import type { WorkspaceSummary } from '@/types/workspace';

interface CustomerTagCatalogSectionProps {
  tenantId: string;
  userSub: string | undefined;
  workspace: WorkspaceSummary;
  refreshUser: () => Promise<AuthUser | null>;
}

export function CustomerTagCatalogSection({
  tenantId,
  userSub,
  workspace,
  refreshUser,
}: CustomerTagCatalogSectionProps) {
  const queryClient = useQueryClient();
  const canManage = canManageCustomerTags(workspace);
  const tagsQuery = useQuery(tenantTagsQueryOptions(userSub, tenantId));

  const [editingTag, setEditingTag] = useState<CustomerTag | null>(null);
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [formValues, setFormValues] = useState<TagFormValues>(() => toTagFormValues());
  const [formErrors, setFormErrors] = useState<TagFormErrors>({});
  const [actionError, setActionError] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

  const createMutation = useMutation({
    mutationFn: (payload: { name: string; color?: string | null }) =>
      createCustomerTag(tenantId, payload),
    onSuccess: () => {
      invalidateTenantTags(queryClient, userSub, tenantId);
      setShowCreateForm(false);
      setFormValues(toTagFormValues());
      setFormErrors({});
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to create tag.',
      ).then(setActionError);
    },
  });

  const updateMutation = useMutation({
    mutationFn: ({ tagId, name, color }: { tagId: string; name: string; color?: string | null }) =>
      updateCustomerTag(tenantId, tagId, { name, color }),
    onSuccess: () => {
      invalidateTenantTags(queryClient, userSub, tenantId);
      setEditingTag(null);
      setFormValues(toTagFormValues());
      setFormErrors({});
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update tag.',
      ).then(setActionError);
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (tagId: string) => deleteCustomerTag(tenantId, tagId),
    onSuccess: () => {
      invalidateTenantTags(queryClient, userSub, tenantId);
      setConfirmDeleteId(null);
      setActionError(null);
    },
    onError: (error) => {
      setConfirmDeleteId(null);
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to delete tag.',
      ).then(setActionError);
    },
  });

  const isMutating =
    createMutation.isPending || updateMutation.isPending || deleteMutation.isPending;

  function openCreate() {
    setEditingTag(null);
    setShowCreateForm(true);
    setFormValues(toTagFormValues());
    setFormErrors({});
    setActionError(null);
  }

  function openEdit(tag: CustomerTag) {
    setShowCreateForm(false);
    setEditingTag(tag);
    setFormValues(toTagFormValues(tag));
    setFormErrors({});
    setActionError(null);
  }

  function cancelForm() {
    setShowCreateForm(false);
    setEditingTag(null);
    setFormErrors({});
    setActionError(null);
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canManage || isMutating) {
      return;
    }

    const validation = validateTagForm(formValues);
    if (!validation.valid) {
      setFormErrors(validation.errors);
      return;
    }

    setFormErrors({});
    setActionError(null);
    if (editingTag) {
      updateMutation.mutate({
        tagId: editingTag.id,
        name: validation.payload.name,
        color: validation.payload.color,
      });
    } else {
      createMutation.mutate(validation.payload);
    }
  }

  const isLoading = tagsQuery.isPending || (tagsQuery.isError && tagsQuery.isFetching);

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <Tag className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            <CardTitle className="text-base">Workspace Tag Catalog</CardTitle>
          </div>
          <CardDescription>
            Shared labels available across all customers in this workspace.
          </CardDescription>
        </div>

        {canManage && !showCreateForm && !editingTag && (
          <Button type="button" size="sm" variant="outline" onClick={openCreate}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            New tag
          </Button>
        )}
      </CardHeader>

      <CardContent className="space-y-4">
        {!canManage && (
          <div
            role="note"
            className="flex items-center gap-2 rounded-md border bg-muted/40 px-3 py-2 text-xs text-muted-foreground"
          >
            <Lock className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
            <span>
              Everyone can assign existing tags to customers; managing the tag catalog needs the permission to manage records.
            </span>
          </div>
        )}

        {actionError !== null && (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            <span>{actionError}</span>
          </div>
        )}

        {canManage && (showCreateForm || editingTag !== null) && (
          <form
            onSubmit={handleSubmit}
            noValidate
            className="rounded-lg border bg-muted/20 p-4 space-y-3"
          >
            <p className="text-sm font-medium">
              {editingTag ? `Edit tag "${editingTag.name}"` : 'Create tag'}
            </p>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <label htmlFor="tag-catalog-name" className="text-xs font-medium">
                  Name <span className="text-destructive">*</span>
                </label>
                <input
                  id="tag-catalog-name"
                  type="text"
                  value={formValues.name}
                  disabled={isMutating}
                  placeholder="e.g., VIP"
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, name: event.target.value }))
                  }
                  className={cn(
                    'flex h-9 w-full rounded-md border bg-background px-3 text-sm',
                    formErrors.name ? 'border-destructive' : 'border-input',
                  )}
                />
                {formErrors.name && <p className="text-xs text-destructive">{formErrors.name}</p>}
              </div>

              <div className="space-y-1.5">
                <label htmlFor="tag-catalog-color" className="text-xs font-medium">
                  Hex Color (optional)
                </label>
                <input
                  id="tag-catalog-color"
                  type="text"
                  value={formValues.color}
                  disabled={isMutating}
                  placeholder="#2563EB"
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, color: event.target.value }))
                  }
                  className={cn(
                    'flex h-9 w-full rounded-md border bg-background px-3 text-sm font-mono',
                    formErrors.color ? 'border-destructive' : 'border-input',
                  )}
                />
                {formErrors.color && <p className="text-xs text-destructive">{formErrors.color}</p>}
              </div>
            </div>
            <div className="flex items-center justify-end gap-2">
              <Button type="button" size="sm" variant="outline" onClick={cancelForm} disabled={isMutating}>
                Cancel
              </Button>
              <Button type="submit" size="sm" disabled={isMutating}>
                {isMutating && <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />}
                {editingTag ? 'Save tag' : 'Create tag'}
              </Button>
            </div>
          </form>
        )}

        {isLoading ? (
          <div role="status" className="flex items-center gap-2 text-sm text-muted-foreground py-2">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading workspace tags...</span>
          </div>
        ) : tagsQuery.isError || tagsQuery.data === undefined ? (
          <div role="alert" className="space-y-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
            <p className="text-destructive">
              {getErrorMessage(tagsQuery.error, 'Unable to load workspace tags.')}
            </p>
            <Button
              type="button"
              size="sm"
              variant="outline"
              onClick={() =>
                void retryWorkspaceQuery(
                  tagsQuery.error,
                  () => tagsQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
              Retry tags
            </Button>
          </div>
        ) : tagsQuery.data.length === 0 ? (
          <p className="text-sm text-muted-foreground">No tags created in this workspace yet.</p>
        ) : (
          <div className="flex flex-wrap gap-2">
            {tagsQuery.data.map((tag) => (
              <div
                key={tag.id}
                className="inline-flex items-center gap-1.5 rounded-lg border bg-background px-2.5 py-1 text-sm"
              >
                {tag.color && (
                  <span
                    className="h-2.5 w-2.5 rounded-full border"
                    style={{ backgroundColor: tag.color }}
                    aria-hidden="true"
                  />
                )}
                <Badge variant="secondary" className="border-0 bg-transparent px-0 font-medium">
                  {tag.name}
                </Badge>
                {canManage && (
                  <>
                    <button
                      type="button"
                      aria-label={`Edit tag ${tag.name}`}
                      disabled={isMutating}
                      onClick={() => openEdit(tag)}
                      className="rounded p-0.5 text-muted-foreground hover:text-foreground"
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                    {confirmDeleteId === tag.id ? (
                      <span className="inline-flex items-center gap-1 pl-1">
                        <Button
                          type="button"
                          size="sm"
                          variant="destructive"
                          className="h-6 px-2 text-xs"
                          disabled={isMutating}
                          onClick={() => deleteMutation.mutate(tag.id)}
                        >
                          Confirm
                        </Button>
                        <Button
                          type="button"
                          size="sm"
                          variant="ghost"
                          className="h-6 px-1.5 text-xs"
                          disabled={isMutating}
                          onClick={() => setConfirmDeleteId(null)}
                        >
                          Cancel
                        </Button>
                      </span>
                    ) : (
                      <button
                        type="button"
                        aria-label={`Delete tag ${tag.name}`}
                        disabled={isMutating}
                        onClick={() => setConfirmDeleteId(tag.id)}
                        className="rounded p-0.5 text-muted-foreground hover:text-destructive"
                      >
                        <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                      </button>
                    )}
                  </>
                )}
              </div>
            ))}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
