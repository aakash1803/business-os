import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Loader2, Lock, MessageSquareText, Pencil, RefreshCw, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  handleCustomerMutationError,
  NOTE_MAX_LENGTH,
  validateNoteContent,
} from '@/features/customers/customer-form';
import {
  customerNotesQueryOptions,
  invalidateCustomerNotes,
} from '@/features/customers/customer-query';
import {
  canDeleteCustomerNote,
  formatAuditTimestamp,
} from '@/features/customers/customer-state';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import {
  createCustomerNote,
  deleteCustomerNote,
  updateCustomerNote,
} from '@/services/customer-service';
import type { AuthUser } from '@/types/auth';
import type { CustomerNote } from '@/types/customer';
import type { WorkspaceSummary } from '@/types/workspace';

interface CustomerNotesSectionProps {
  tenantId: string;
  customerId: string;
  userSub: string | undefined;
  workspace: WorkspaceSummary;
  refreshUser: () => Promise<AuthUser | null>;
}

export function CustomerNotesSection({
  tenantId,
  customerId,
  userSub,
  workspace,
  refreshUser,
}: CustomerNotesSectionProps) {
  const queryClient = useQueryClient();
  const canDelete = canDeleteCustomerNote(workspace);
  const notesQuery = useQuery(customerNotesQueryOptions(userSub, tenantId, customerId));

  const [newContent, setNewContent] = useState('');
  const [newError, setNewError] = useState<string | null>(null);
  const [editingNoteId, setEditingNoteId] = useState<string | null>(null);
  const [editingContent, setEditingContent] = useState('');
  const [editError, setEditError] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const createMutation = useMutation({
    mutationFn: (content: string) => createCustomerNote(tenantId, customerId, { content }),
    onSuccess: () => {
      invalidateCustomerNotes(queryClient, userSub, tenantId, customerId);
      setNewContent('');
      setNewError(null);
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to save note.',
      ).then(setActionError);
    },
  });

  const updateMutation = useMutation({
    mutationFn: ({ noteId, content }: { noteId: string; content: string }) =>
      updateCustomerNote(tenantId, customerId, noteId, { content }),
    onSuccess: () => {
      invalidateCustomerNotes(queryClient, userSub, tenantId, customerId);
      setEditingNoteId(null);
      setEditingContent('');
      setEditError(null);
      setActionError(null);
    },
    onError: (error) => {
      void handleCustomerMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update note.',
      ).then(setActionError);
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (noteId: string) => deleteCustomerNote(tenantId, customerId, noteId),
    onSuccess: () => {
      invalidateCustomerNotes(queryClient, userSub, tenantId, customerId);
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
        'Unable to delete note.',
      ).then(setActionError);
    },
  });

  const isMutating =
    createMutation.isPending || updateMutation.isPending || deleteMutation.isPending;

  function handleAddNote(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isMutating) {
      return;
    }

    const validation = validateNoteContent(newContent);
    if (!validation.valid) {
      setNewError(validation.error);
      return;
    }

    setNewError(null);
    setActionError(null);
    createMutation.mutate(validation.content);
  }

  function startEdit(note: CustomerNote) {
    setEditingNoteId(note.id);
    setEditingContent(note.content);
    setEditError(null);
    setConfirmDeleteId(null);
    setActionError(null);
  }

  function handleSaveEdit(event: FormEvent<HTMLFormElement>, noteId: string) {
    event.preventDefault();
    if (isMutating) {
      return;
    }

    const validation = validateNoteContent(editingContent);
    if (!validation.valid) {
      setEditError(validation.error);
      return;
    }

    setEditError(null);
    setActionError(null);
    updateMutation.mutate({ noteId, content: validation.content });
  }

  const isLoading = notesQuery.isPending || (notesQuery.isError && notesQuery.isFetching);

  return (
    <Card>
      <CardHeader className="space-y-1">
        <div className="flex items-center gap-2">
          <MessageSquareText className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          <CardTitle className="text-lg">Notes</CardTitle>
        </div>
        <CardDescription>Internal notes and observations attached to this customer.</CardDescription>
      </CardHeader>

      <CardContent className="space-y-4">
        {!canDelete && (
          <div
            role="note"
            className="flex items-center gap-2 rounded-md border bg-muted/40 px-3 py-2 text-xs text-muted-foreground"
          >
            <Lock className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
            <span>
              Everyone can create and edit notes; deleting notes needs the permission to manage records.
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

        <form onSubmit={handleAddNote} noValidate className="space-y-2">
          <div className="flex items-center justify-between gap-2">
            <label htmlFor="new-customer-note" className="text-sm font-medium leading-none">
              Add a note
            </label>
            <span className="text-xs text-muted-foreground">
              {newContent.trim().length}/{NOTE_MAX_LENGTH}
            </span>
          </div>
          <textarea
            id="new-customer-note"
            rows={2}
            value={newContent}
            disabled={isMutating}
            placeholder="Record follow-up context, preferences, or billing instructions..."
            onChange={(event) => {
              setNewContent(event.target.value);
              if (newError !== null) {
                setNewError(null);
              }
            }}
            className={cn(
              'flex w-full rounded-md border bg-background px-3 py-2 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50',
              newError !== null ? 'border-destructive' : 'border-input',
            )}
          />
          {newError !== null && <p className="text-xs text-destructive">{newError}</p>}
          <div className="flex justify-end">
            <Button type="submit" size="sm" disabled={isMutating}>
              {createMutation.isPending && (
                <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
              )}
              Add note
            </Button>
          </div>
        </form>

        {isLoading ? (
          <div role="status" className="flex items-center gap-2 py-3 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading notes...</span>
          </div>
        ) : notesQuery.isError || notesQuery.data === undefined ? (
          <div role="alert" className="space-y-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
            <p className="text-destructive">
              {getErrorMessage(notesQuery.error, 'Unable to load customer notes.')}
            </p>
            <Button
              type="button"
              size="sm"
              variant="outline"
              onClick={() =>
                void retryWorkspaceQuery(
                  notesQuery.error,
                  () => notesQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
              Retry notes
            </Button>
          </div>
        ) : notesQuery.data.length === 0 ? (
          <p className="text-sm text-muted-foreground">No notes added for this customer yet.</p>
        ) : (
          <ul className="space-y-3">
            {notesQuery.data.map((note) => (
              <li key={note.id} className="rounded-lg border p-3.5 space-y-2">
                {editingNoteId === note.id ? (
                  <form
                    onSubmit={(event) => handleSaveEdit(event, note.id)}
                    noValidate
                    className="space-y-2"
                  >
                    <textarea
                      rows={3}
                      value={editingContent}
                      disabled={isMutating}
                      aria-label="Edit note content"
                      onChange={(event) => {
                        setEditingContent(event.target.value);
                        if (editError !== null) {
                          setEditError(null);
                        }
                      }}
                      className={cn(
                        'flex w-full rounded-md border bg-background px-3 py-2 text-sm',
                        editError !== null ? 'border-destructive' : 'border-input',
                      )}
                    />
                    {editError !== null && <p className="text-xs text-destructive">{editError}</p>}
                    <div className="flex justify-end gap-2">
                      <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        disabled={isMutating}
                        onClick={() => setEditingNoteId(null)}
                      >
                        Cancel
                      </Button>
                      <Button type="submit" size="sm" disabled={isMutating}>
                        Save note
                      </Button>
                    </div>
                  </form>
                ) : (
                  <>
                    <p className="whitespace-pre-wrap text-sm text-foreground">{note.content}</p>
                    <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
                      <span>Updated {formatAuditTimestamp(note.updatedAt)}</span>
                      <div className="flex items-center gap-2">
                        <Button
                          type="button"
                          size="sm"
                          variant="ghost"
                          disabled={isMutating}
                          onClick={() => startEdit(note)}
                        >
                          <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                          Edit
                        </Button>
                        {canDelete &&
                          (confirmDeleteId === note.id ? (
                            <span className="inline-flex items-center gap-1">
                              <Button
                                type="button"
                                size="sm"
                                variant="destructive"
                                disabled={isMutating}
                                onClick={() => deleteMutation.mutate(note.id)}
                              >
                                Confirm delete
                              </Button>
                              <Button
                                type="button"
                                size="sm"
                                variant="ghost"
                                disabled={isMutating}
                                onClick={() => setConfirmDeleteId(null)}
                              >
                                Cancel
                              </Button>
                            </span>
                          ) : (
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              disabled={isMutating}
                              onClick={() => setConfirmDeleteId(note.id)}
                            >
                              <Trash2 className="h-3.5 w-3.5 text-destructive" aria-hidden="true" />
                              Delete
                            </Button>
                          ))}
                      </div>
                    </div>
                  </>
                )}
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
