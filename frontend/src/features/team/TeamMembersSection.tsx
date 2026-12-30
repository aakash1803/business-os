import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, CheckCircle2, Loader2, RefreshCw, Users } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  canManageTeam,
  countActiveOwners,
  formatDateTimeDisplay,
  formatMembershipStatus,
  handleTeamMutationError,
  isLastActiveOwner,
} from '@/features/team/team-form';
import {
  invalidateTeamMembers,
  staffRolesQueryOptions,
  tenantMembersQueryOptions,
} from '@/features/team/team-query';
import { RolePicker } from '@/features/team/RolePicker';
import { formatTenantRole, retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import {
  updateTenantMemberRole,
  updateTenantMemberRoles,
  updateTenantMemberStatus,
} from '@/services/team-service';
import type { AuthUser } from '@/types/auth';
import type { ManageableMemberStatus, TenantMember, TenantMembershipStatus } from '@/types/team';
import type { TenantRole } from '@/types/workspace';

interface TeamMembersSectionProps {
  tenantId: string;
  userSub: string | undefined;
  actorRole: TenantRole;
  refreshUser: () => Promise<AuthUser | null>;
}

const STATUS_FILTER_OPTIONS: Array<{ value: '' | TenantMembershipStatus; label: string }> = [
  { value: '', label: 'All statuses' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'SUSPENDED', label: 'Suspended' },
  { value: 'INVITED', label: 'Invited' },
];

function statusBadgeVariant(status: TenantMembershipStatus): 'default' | 'secondary' | 'outline' {
  switch (status) {
    case 'ACTIVE':
      return 'secondary';
    case 'SUSPENDED':
      return 'outline';
    case 'INVITED':
      return 'outline';
  }
}

export function TeamMembersSection({
  tenantId,
  userSub,
  actorRole,
  refreshUser,
}: TeamMembersSectionProps) {
  const queryClient = useQueryClient();
  const [statusFilter, setStatusFilter] = useState<'' | TenantMembershipStatus>('');
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  useEffect(() => {
    setStatusFilter('');
    setActionError(null);
    setActionSuccess(null);
  }, [tenantId]);

  const membersQuery = useQuery(
    tenantMembersQueryOptions(
      userSub,
      tenantId,
      statusFilter ? { status: statusFilter } : {},
    ),
  );

  const roleMutation = useMutation({
    mutationFn: (params: { membershipId: string; role: TenantRole }) =>
      updateTenantMemberRole(tenantId, params.membershipId, { role: params.role }),
    onSuccess: (updatedMember) => {
      invalidateTeamMembers(queryClient, userSub, tenantId);
      setActionError(null);
      setActionSuccess(
        `Updated ${updatedMember.email} role to ${formatTenantRole(updatedMember.role)}.`,
      );
    },
    onError: (error) => {
      setActionSuccess(null);
      void handleTeamMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update member role right now.',
      ).then((message) => {
        setActionError(message);
      });
    },
  });

  const staffRoles =
    useQuery({
      ...staffRolesQueryOptions(userSub, tenantId),
      enabled: Boolean(userSub) && canManageTeam(actorRole),
    }).data ?? [];

  const rolesMutation = useMutation({
    mutationFn: (params: { membershipId: string; roleIds: string[] }) =>
      updateTenantMemberRoles(tenantId, params.membershipId, params.roleIds),
    onSuccess: (updatedMember) => {
      invalidateTeamMembers(queryClient, userSub, tenantId);
      setActionError(null);
      setActionSuccess(`Updated the roles of ${updatedMember.email}.`);
    },
    onError: (error) => {
      setActionSuccess(null);
      void handleTeamMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update roles right now.',
      ).then((message) => {
        setActionError(message);
      });
    },
  });

  const statusMutation = useMutation({
    mutationFn: (params: { membershipId: string; status: ManageableMemberStatus }) =>
      updateTenantMemberStatus(tenantId, params.membershipId, { status: params.status }),
    onSuccess: (updatedMember) => {
      invalidateTeamMembers(queryClient, userSub, tenantId);
      setActionError(null);
      setActionSuccess(
        `${updatedMember.email} is now ${formatMembershipStatus(updatedMember.status).toLowerCase()}.`,
      );
    },
    onError: (error) => {
      setActionSuccess(null);
      void handleTeamMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update member status right now.',
      ).then((message) => {
        setActionError(message);
      });
    },
  });

  const members = membersQuery.data ?? [];
  const activeOwnerCount = countActiveOwners(members);
  const isMutating =
    roleMutation.isPending || rolesMutation.isPending || statusMutation.isPending;
  const actorCanManage = canManageTeam(actorRole);

  return (
    <Card>
      <CardHeader>
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <CardTitle className="flex items-center gap-2 text-lg">
              <Users className="h-5 w-5 text-slate-600" />
              Team Members
            </CardTitle>
            <CardDescription className="mt-1">
              Active and suspended workspace members along with their assigned access roles.
            </CardDescription>
          </div>

          <div className="w-full sm:w-48">
            <label htmlFor="member-status-filter" className="sr-only">
              Filter members by status
            </label>
            <select
              id="member-status-filter"
              value={statusFilter}
              onChange={(event) =>
                setStatusFilter(event.target.value as '' | TenantMembershipStatus)
              }
              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              {STATUS_FILTER_OPTIONS.map((option) => (
                <option key={option.label} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
        </div>
      </CardHeader>

      <CardContent className="space-y-4">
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

        {membersQuery.isLoading ? (
          <div className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Loading team members...</span>
          </div>
        ) : membersQuery.isError ? (
          <div className="flex flex-col items-start gap-3 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900">
            <div className="flex items-start gap-2">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
              <span>
                {getErrorMessage(
                  membersQuery.error,
                  'Unable to load team members right now.',
                )}
              </span>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(
                  membersQuery.error,
                  membersQuery.refetch,
                  refreshUser,
                )
              }
            >
              <RefreshCw className="mr-2 h-3.5 w-3.5" />
              Retry
            </Button>
          </div>
        ) : members.length === 0 ? (
          <div className="rounded-lg border border-dashed border-slate-300 px-4 py-8 text-center text-sm text-muted-foreground">
            {statusFilter
              ? `No team members with status "${formatMembershipStatus(statusFilter)}".`
              : 'No team members found in this workspace.'}
          </div>
        ) : (
          <div className="divide-y divide-slate-200 rounded-lg border border-slate-200 bg-white">
            {members.map((member: TenantMember) => {
              const displayName = member.name?.trim() || member.email;
              const lastOwnerLocked = isLastActiveOwner(member, activeOwnerCount);
              const showStatusAction =
                actorCanManage && (member.status === 'ACTIVE' || member.status === 'SUSPENDED');
              const nextStatus: ManageableMemberStatus =
                member.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';

              return (
                <div
                  key={member.membershipId}
                  className="flex flex-col gap-3 px-4 py-3.5 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-semibold text-slate-900">{displayName}</span>
                      <Badge variant="outline">{formatTenantRole(member.role)}</Badge>
                      {member.roles?.map((held) => (
                        <Badge key={held.roleId} variant="secondary">
                          {held.name}
                        </Badge>
                      ))}
                      <Badge
                        variant={statusBadgeVariant(member.status)}
                        className={
                          member.status === 'SUSPENDED'
                            ? 'border-red-200 bg-red-50 text-red-800'
                            : undefined
                        }
                      >
                        {formatMembershipStatus(member.status)}
                      </Badge>
                    </div>
                    <p className="text-sm text-slate-600">{member.email}</p>
                    <p className="text-xs text-muted-foreground">
                      Joined {formatDateTimeDisplay(member.createdAt)}
                      {member.updatedAt !== member.createdAt
                        ? ` · Updated ${formatDateTimeDisplay(member.updatedAt)}`
                        : ''}
                    </p>
                    {member.onboardingPending ? (
                      <p className="text-xs font-medium text-amber-700">
                        Onboarding not completed
                      </p>
                    ) : null}
                    {actorRole === 'OWNER' && member.role !== 'OWNER' ? (
                      <Link
                        to={`/workspaces/${member.tenantId}/team/${member.membershipId}`}
                        className="inline-block text-xs font-medium text-primary underline-offset-4 hover:underline"
                      >
                        View details
                      </Link>
                    ) : null}
                    {actorCanManage && member.role !== 'OWNER' && staffRoles.length > 0 ? (
                      <RolePicker
                        roles={staffRoles}
                        label={`Roles of ${member.email}`}
                        selected={member.roles?.map((held) => held.roleId) ?? []}
                        disabled={isMutating}
                        onChange={(roleIds) =>
                          rolesMutation.mutate({ membershipId: member.membershipId, roleIds })
                        }
                      />
                    ) : null}
                  </div>

                  {actorCanManage ? (
                    <div className="flex flex-wrap items-center gap-2">
                      {lastOwnerLocked ? (
                        <span className="text-xs text-muted-foreground">
                          Last active owner protected
                        </span>
                      ) : (
                        <>
                            <div className="flex items-center gap-2">
                              <label
                                htmlFor={`member-role-${member.membershipId}`}
                                className="sr-only"
                              >
                                Access for {member.email}
                              </label>
                              <select
                                id={`member-role-${member.membershipId}`}
                                value={member.role}
                                disabled={isMutating}
                                onChange={(event) => {
                                  const nextRole = event.target.value as TenantRole;
                                  if (nextRole === member.role) {
                                    return;
                                  }
                                  roleMutation.mutate({
                                    membershipId: member.membershipId,
                                    role: nextRole,
                                  });
                                }}
                                className="h-8 rounded-md border border-input bg-background px-2.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                              >
                                {(['OWNER', 'STAFF'] as const).map((roleOption) => (
                                  <option key={roleOption} value={roleOption}>
                                    {formatTenantRole(roleOption)}
                                  </option>
                                ))}
                              </select>
                            </div>

                          {showStatusAction ? (
                            <Button
                              type="button"
                              variant={member.status === 'ACTIVE' ? 'outline' : 'secondary'}
                              size="sm"
                              disabled={isMutating}
                              onClick={() =>
                                statusMutation.mutate({
                                  membershipId: member.membershipId,
                                  status: nextStatus,
                                })
                              }
                            >
                              {member.status === 'ACTIVE' ? 'Suspend' : 'Activate'}
                            </Button>
                          ) : null}
                        </>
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
