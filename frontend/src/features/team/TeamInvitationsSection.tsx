import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  CheckCircle2,
  Copy,
  Link2,
  Loader2,
  MailPlus,
  RefreshCw,
  X,
} from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { buildInvitationAcceptUrl } from '@/features/team/invitation-token';
import {
  formatDateTimeDisplay,
  formatInvitationStatus,
  handleTeamMutationError,
  MAX_INVITE_EMAIL_LENGTH,
  validateInviteForm,
} from '@/features/team/team-form';
import {
  invalidateTeamInvitations,
  staffRolesQueryOptions,
  tenantInvitationsQueryOptions,
} from '@/features/team/team-query';
import { RolePicker } from '@/features/team/RolePicker';
import { formatTenantRole, retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { env } from '@/lib/env';
import { getErrorMessage } from '@/lib/errors';
import { createTenantInvitation, revokeTenantInvitation } from '@/services/team-service';
import type { AuthUser } from '@/types/auth';
import type {
  CreateTenantInvitationRequest,
  CreateTenantInvitationResponse,
  TenantInvitation,
  TenantInvitationStatus,
} from '@/types/team';

interface TeamInvitationsSectionProps {
  tenantId: string;
  userSub: string | undefined;
  refreshUser: () => Promise<AuthUser | null>;
}

const INVITATION_FILTER_OPTIONS: Array<{ value: '' | TenantInvitationStatus; label: string }> = [
  { value: '', label: 'All statuses' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'ACCEPTED', label: 'Accepted' },
  { value: 'REVOKED', label: 'Revoked' },
  { value: 'EXPIRED', label: 'Expired' },
];

function invitationStatusBadgeVariant(
  status: TenantInvitationStatus,
): 'default' | 'secondary' | 'outline' {
  switch (status) {
    case 'PENDING':
      return 'default';
    case 'ACCEPTED':
      return 'secondary';
    case 'REVOKED':
      return 'outline';
    case 'EXPIRED':
      return 'outline';
  }
}

export function TeamInvitationsSection({
  tenantId,
  userSub,
  refreshUser,
}: TeamInvitationsSectionProps) {
  const queryClient = useQueryClient();
  const [statusFilter, setStatusFilter] = useState<'' | TenantInvitationStatus>('');
  const [isInviteOpen, setIsInviteOpen] = useState(false);
  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteRoleIds, setInviteRoleIds] = useState<string[]>([]);
  const staffRoles = useQuery(staffRolesQueryOptions(userSub, tenantId)).data ?? [];
  const [formError, setFormError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const [oneTimeInvite, setOneTimeInvite] = useState<CreateTenantInvitationResponse | null>(null);
  const [copyFeedback, setCopyFeedback] = useState<string | null>(null);
  const [confirmRevokeId, setConfirmRevokeId] = useState<string | null>(null);

  const isSubmittingRef = useRef(false);
  const previousTenantIdRef = useRef(tenantId);

  useEffect(() => {
    if (previousTenantIdRef.current !== tenantId) {
      previousTenantIdRef.current = tenantId;
      setStatusFilter('');
      setIsInviteOpen(false);
      setInviteEmail('');
      setInviteRoleIds([]);
      setFormError(null);
      setActionError(null);
      setActionSuccess(null);
      setOneTimeInvite(null);
      setCopyFeedback(null);
      setConfirmRevokeId(null);
    }
  }, [tenantId]);

  const invitationsQuery = useQuery(
    tenantInvitationsQueryOptions(
      userSub,
      tenantId,
      statusFilter ? { status: statusFilter } : {},
      true,
    ),
  );

  const createMutation = useMutation({
    mutationFn: (payload: CreateTenantInvitationRequest) =>
      createTenantInvitation(tenantId, payload),
    onSuccess: (created) => {
      isSubmittingRef.current = false;
      invalidateTeamInvitations(queryClient, userSub, tenantId);
      setIsInviteOpen(false);
      setInviteEmail('');
      setInviteRoleIds([]);
      setFormError(null);
      setActionError(null);
      setActionSuccess(null);
      setCopyFeedback(null);
      setOneTimeInvite(created);
    },
    onError: (error) => {
      isSubmittingRef.current = false;
      void handleTeamMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to create invitation right now.',
      ).then((message) => {
        setFormError(message);
      });
    },
  });

  const revokeMutation = useMutation({
    mutationFn: (invitationId: string) => revokeTenantInvitation(tenantId, invitationId),
    onSuccess: (revoked) => {
      invalidateTeamInvitations(queryClient, userSub, tenantId);
      setConfirmRevokeId(null);
      setActionError(null);
      setActionSuccess(`Revoked invitation for ${revoked.email}.`);
    },
    onError: (error) => {
      void handleTeamMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to revoke invitation right now.',
      ).then((message) => {
        setActionError(message);
      });
    },
  });

  function handleInviteSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (createMutation.isPending || isSubmittingRef.current) {
      return;
    }

    const validation = validateInviteForm(inviteEmail, inviteRoleIds);
    if (!validation.valid) {
      setFormError(validation.error);
      return;
    }

    setFormError(null);
    setActionError(null);
    setActionSuccess(null);
    isSubmittingRef.current = true;
    createMutation.mutate(validation.payload);
  }

  async function handleCopyInvitationLink(inviteUrl: string) {
    try {
      if (typeof navigator === 'undefined' || !navigator.clipboard?.writeText) {
        setCopyFeedback('Clipboard access is unavailable. Copy the link above, then dismiss.');
        return;
      }
      await navigator.clipboard.writeText(inviteUrl);
      // Clear the raw token from component state immediately after successful copy.
      setOneTimeInvite(null);
      setCopyFeedback(
        'Invitation link copied to clipboard and cleared from view. Share it directly with the invitee.',
      );
    } catch {
      setCopyFeedback('Unable to copy automatically. Copy the link above, then click Dismiss.');
    }
  }

  function handleDismissOneTimeInvite() {
    setOneTimeInvite(null);
    setCopyFeedback(null);
  }

  const invitations = invitationsQuery.data ?? [];
  const generatedInviteUrl = oneTimeInvite
    ? buildInvitationAcceptUrl(env.frontendBaseUrl, oneTimeInvite.invitationToken)
    : null;

  return (
    <Card>
      <CardHeader>
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <CardTitle className="flex items-center gap-2 text-lg">
              <MailPlus className="h-5 w-5 text-slate-600" />
              Invitations
            </CardTitle>
            <CardDescription className="mt-1">
              Invite employees by email and track pending, accepted, revoked, or expired
              invitations.
            </CardDescription>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="w-40">
              <label htmlFor="invitation-status-filter" className="sr-only">
                Filter invitations by status
              </label>
              <select
                id="invitation-status-filter"
                value={statusFilter}
                onChange={(event) =>
                  setStatusFilter(event.target.value as '' | TenantInvitationStatus)
                }
                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                {INVITATION_FILTER_OPTIONS.map((option) => (
                  <option key={option.label} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </div>

            {!isInviteOpen ? (
              <Button
                type="button"
                size="sm"
                onClick={() => {
                  setIsInviteOpen(true);
                  setFormError(null);
                  setActionError(null);
                  setActionSuccess(null);
                }}
              >
                <MailPlus className="mr-1.5 h-4 w-4" />
                Invite member
              </Button>
            ) : null}
          </div>
        </div>
      </CardHeader>

      <CardContent className="space-y-4">
        {oneTimeInvite && generatedInviteUrl ? (
          <div
            role="status"
            className="space-y-3 rounded-lg border border-blue-200 bg-blue-50 p-4 text-sm text-blue-950"
          >
            <div className="flex items-start justify-between gap-2">
              <div className="space-y-1">
                <p className="flex items-center gap-1.5 font-semibold">
                  <Link2 className="h-4 w-4 text-blue-700" />
                  Invitation link ready for {oneTimeInvite.email}
                </p>
                <p className="text-xs text-blue-900">
                  Email delivery is not enabled yet. Share this one-time invitation link directly
                  with the invitee. For security, it will be cleared after copying or closing.
                </p>
              </div>
              <Button
                type="button"
                variant="ghost"
                size="sm"
                aria-label="Dismiss invitation link"
                onClick={handleDismissOneTimeInvite}
              >
                <X className="h-4 w-4" />
              </Button>
            </div>

            <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
              <input
                type="text"
                readOnly
                aria-label="Generated invitation link"
                value={generatedInviteUrl}
                className="h-9 flex-1 rounded-md border border-blue-200 bg-white px-3 font-mono text-xs text-slate-900"
              />
              <Button
                type="button"
                size="sm"
                onClick={() => void handleCopyInvitationLink(generatedInviteUrl)}
              >
                <Copy className="mr-1.5 h-3.5 w-3.5" />
                Copy invitation link
              </Button>
            </div>

            {copyFeedback ? <p className="text-xs font-medium text-blue-900">{copyFeedback}</p> : null}
          </div>
        ) : copyFeedback ? (
          <div
            role="status"
            className="flex items-center justify-between gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900"
          >
            <div className="flex items-start gap-2">
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
              <span>{copyFeedback}</span>
            </div>
            <Button
              type="button"
              variant="ghost"
              size="sm"
              aria-label="Dismiss copy confirmation"
              onClick={() => setCopyFeedback(null)}
            >
              <X className="h-4 w-4" />
            </Button>
          </div>
        ) : null}

        {isInviteOpen ? (
          <form
            onSubmit={handleInviteSubmit}
            noValidate
            className="space-y-4 rounded-lg border border-slate-300 bg-slate-50/70 p-4"
          >
            <h3 className="text-sm font-semibold text-slate-900">Invite a team member</h3>

            {formError ? (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
                <span>{formError}</span>
              </div>
            ) : null}

            <div className="space-y-3">
              <div className="max-w-md">
                <label
                  htmlFor="invite-email"
                  className="mb-1 block text-xs font-medium text-slate-700"
                >
                  Email address
                </label>
                <input
                  id="invite-email"
                  type="email"
                  maxLength={MAX_INVITE_EMAIL_LENGTH}
                  value={inviteEmail}
                  disabled={createMutation.isPending}
                  placeholder="employee@example.com"
                  onChange={(event) => {
                    setFormError(null);
                    setInviteEmail(event.target.value);
                  }}
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                />
              </div>

              <div className="space-y-1.5">
                <p className="text-xs font-medium text-slate-700">Roles</p>
                {staffRoles.length > 0 ? (
                  <RolePicker
                    roles={staffRoles}
                    label="Roles for the new employee"
                    selected={inviteRoleIds}
                    disabled={createMutation.isPending}
                    onChange={setInviteRoleIds}
                  />
                ) : (
                  <p className="text-xs text-muted-foreground">
                    No roles yet. Without one, the employee sees only their own work.
                  </p>
                )}
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-end gap-2">
              <Button
                type="button"
                variant="outline"
                disabled={createMutation.isPending}
                onClick={() => {
                  setIsInviteOpen(false);
                  setFormError(null);
                  setInviteEmail('');
                  setInviteRoleIds([]);
                }}
              >
                Cancel
              </Button>
              <Button type="submit" disabled={createMutation.isPending}>
                {createMutation.isPending ? (
                  <>
                    <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                    Creating invitation...
                  </>
                ) : (
                  'Send invitation'
                )}
              </Button>
            </div>
          </form>
        ) : null}

        {actionError ? (
          <div
            role="alert"
            className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
            <span>{actionError}</span>
          </div>
        ) : null}

        {actionSuccess ? (
          <div
            role="status"
            className="flex items-start gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900"
          >
            <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" />
            <span>{actionSuccess}</span>
          </div>
        ) : null}

        {invitationsQuery.isLoading ? (
          <div className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Loading invitations...</span>
          </div>
        ) : invitationsQuery.isError ? (
          <div className="flex flex-col items-start gap-3 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900">
            <div className="flex items-start gap-2">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
              <span>
                {getErrorMessage(
                  invitationsQuery.error,
                  'Unable to load invitations right now.',
                )}
              </span>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(
                  invitationsQuery.error,
                  invitationsQuery.refetch,
                  refreshUser,
                )
              }
            >
              <RefreshCw className="mr-2 h-3.5 w-3.5" />
              Retry
            </Button>
          </div>
        ) : invitations.length === 0 ? (
          <div className="rounded-lg border border-dashed border-slate-300 px-4 py-8 text-center text-sm text-muted-foreground">
            {statusFilter
              ? `No invitations with status "${formatInvitationStatus(statusFilter)}".`
              : 'No invitations have been sent for this workspace yet.'}
          </div>
        ) : (
          <div className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white">
            {invitations.map((invitation: TenantInvitation) => {
              const isConfirmingRevoke = confirmRevokeId === invitation.invitationId;

              return (
                <div
                  key={invitation.invitationId}
                  className="flex flex-col gap-3 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-semibold text-slate-900">
                        {invitation.email}
                      </span>
                      <Badge variant="outline">{formatTenantRole(invitation.role)}</Badge>
                      {invitation.roles?.map((held) => (
                        <Badge key={held.roleId} variant="secondary">
                          {held.name}
                        </Badge>
                      ))}
                      <Badge
                        variant={invitationStatusBadgeVariant(invitation.status)}
                        className={
                          invitation.status === 'REVOKED'
                            ? 'border-red-200 bg-red-50 text-red-800'
                            : undefined
                        }
                      >
                        {formatInvitationStatus(invitation.status)}
                      </Badge>
                    </div>
                    <p className="text-xs text-muted-foreground">
                      Created {formatDateTimeDisplay(invitation.createdAt)} · Expires{' '}
                      {formatDateTimeDisplay(invitation.expiresAt)}
                    </p>
                  </div>

                  {invitation.status === 'PENDING' ? (
                    <div className="flex shrink-0 flex-wrap items-center gap-2">
                      {isConfirmingRevoke ? (
                        <>
                          <Button
                            type="button"
                            variant="destructive"
                            size="sm"
                            disabled={revokeMutation.isPending}
                            onClick={() => revokeMutation.mutate(invitation.invitationId)}
                          >
                            {revokeMutation.isPending ? 'Revoking...' : 'Confirm revoke'}
                          </Button>
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            disabled={revokeMutation.isPending}
                            onClick={() => setConfirmRevokeId(null)}
                          >
                            Cancel
                          </Button>
                        </>
                      ) : (
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          onClick={() => setConfirmRevokeId(invitation.invitationId)}
                        >
                          Revoke
                        </Button>
                      )}
                    </div>
                  ) : null}
                </div>
              );
            })}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
