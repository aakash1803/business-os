import { queryOptions, type QueryClient } from '@tanstack/react-query';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { shouldRetryQuery } from '@/lib/errors';
import {
  getTeamMember,
  listStaffRoles,
  listTenantInvitations,
  listTenantMembers,
} from '@/services/team-service';
import type { InvitationListParams, MemberListParams } from '@/types/team';

export const teamKeys = {
  tenantScope: (userSub?: string | null, tenantId?: string | null) =>
    ['team', userSub ?? null, tenantId ?? null] as const,
  membersRoot: (userSub?: string | null, tenantId?: string | null) =>
    ['team', userSub ?? null, tenantId ?? null, 'members'] as const,
  members: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    params: MemberListParams = {},
  ) =>
    [
      'team',
      userSub ?? null,
      tenantId ?? null,
      'members',
      params.status ?? 'ALL',
    ] as const,
  invitationsRoot: (userSub?: string | null, tenantId?: string | null) =>
    ['team', userSub ?? null, tenantId ?? null, 'invitations'] as const,
  invitations: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    params: InvitationListParams = {},
  ) =>
    [
      'team',
      userSub ?? null,
      tenantId ?? null,
      'invitations',
      params.status ?? 'ALL',
    ] as const,
};

export function teamMemberQueryOptions(
  userSub: string | null | undefined,
  tenantId: string,
  membershipId: string,
) {
  return queryOptions({
    queryKey: [...teamKeys.membersRoot(userSub, tenantId), 'detail', membershipId] as const,
    queryFn: () => getTeamMember(tenantId, membershipId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export function tenantMembersQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  params: MemberListParams = {},
) {
  return queryOptions({
    queryKey: teamKeys.members(userSub, tenantId, params),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listTenantMembers(tenantId, params);
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function tenantInvitationsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  params: InvitationListParams = {},
  canManage = true,
) {
  return queryOptions({
    queryKey: teamKeys.invitations(userSub, tenantId, params),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listTenantInvitations(tenantId, params);
    },
    enabled: Boolean(userSub && tenantId && canManage),
    retry: shouldRetryQuery,
  });
}

export function invalidateTeamMembers(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: teamKeys.membersRoot(userSub, tenantId),
  });
  void queryClient.invalidateQueries({
    queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
  });
  void queryClient.invalidateQueries({
    queryKey: workspacesQueryOptions(userSub).queryKey,
  });
}

export function invalidateTeamInvitations(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: teamKeys.invitationsRoot(userSub, tenantId),
  });
}

export function invalidateAfterInvitationAcceptance(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  // Removed, not just marked stale: the old list does not know that onboarding is now pending.
  queryClient.removeQueries({ queryKey: workspacesQueryOptions(userSub).queryKey });
  void queryClient.invalidateQueries({
    queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
  });
  void queryClient.invalidateQueries({
    queryKey: teamKeys.tenantScope(userSub, tenantId),
  });
}

export function staffRolesQueryOptions(userSub: string | null | undefined, tenantId: string) {
  return queryOptions({
    queryKey: [...teamKeys.tenantScope(userSub, tenantId), 'roles'] as const,
    queryFn: () => listStaffRoles(tenantId),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}
