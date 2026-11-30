import type { QueryClient } from '@tanstack/react-query';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  CreateTenantInvitationRequest,
  InvitableTenantRole,
  TenantInvitationStatus,
  TenantMember,
  TenantMembershipStatus,
} from '@/types/team';
import type { TenantRole } from '@/types/workspace';

export const MAX_INVITE_EMAIL_LENGTH = 320;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function canManageTeam(role: TenantRole): boolean {
  return role === 'OWNER' || role === 'ADMIN';
}

export function countActiveOwners(members: readonly TenantMember[]): number {
  return members.filter(
    (member) => member.role === 'OWNER' && member.status === 'ACTIVE',
  ).length;
}

export function isLastActiveOwner(member: TenantMember, activeOwnerCount: number): boolean {
  return member.role === 'OWNER' && member.status === 'ACTIVE' && activeOwnerCount <= 1;
}

export function canActorModifyMember(actorRole: TenantRole, targetMember: TenantMember): boolean {
  if (!canManageTeam(actorRole)) {
    return false;
  }
  if (actorRole === 'ADMIN' && targetMember.role === 'OWNER') {
    return false;
  }
  return true;
}

export function getEditableRolesForMember(
  actorRole: TenantRole,
  targetMember: TenantMember,
): TenantRole[] {
  if (!canActorModifyMember(actorRole, targetMember)) {
    return [];
  }
  if (actorRole === 'ADMIN') {
    if (targetMember.role === 'ADMIN') {
      // ADMIN cannot assign OWNER or ADMIN roles.
      return [];
    }
    return ['MANAGER', 'STAFF'];
  }
  if (targetMember.role === 'OWNER') {
    return ['OWNER', 'ADMIN', 'MANAGER', 'STAFF'];
  }
  return ['ADMIN', 'MANAGER', 'STAFF'];
}

export function validateInviteForm(
  rawEmail: string,
  role: string,
): { valid: true; payload: CreateTenantInvitationRequest } | { valid: false; error: string } {
  const email = rawEmail.trim().toLowerCase();
  if (!email) {
    return { valid: false, error: 'Email address is required.' };
  }
  if (email.length > MAX_INVITE_EMAIL_LENGTH || !EMAIL_PATTERN.test(email)) {
    return { valid: false, error: 'Please enter a valid email address.' };
  }
  if (role !== 'MANAGER' && role !== 'STAFF') {
    return { valid: false, error: 'Invited role must be Manager or Staff.' };
  }
  return {
    valid: true,
    payload: {
      email,
      role: role as InvitableTenantRole,
    },
  };
}

export function formatMembershipStatus(status: TenantMembershipStatus): string {
  switch (status) {
    case 'ACTIVE':
      return 'Active';
    case 'INVITED':
      return 'Invited';
    case 'SUSPENDED':
      return 'Suspended';
  }
}

export function formatInvitationStatus(status: TenantInvitationStatus): string {
  switch (status) {
    case 'PENDING':
      return 'Pending';
    case 'ACCEPTED':
      return 'Accepted';
    case 'REVOKED':
      return 'Revoked';
    case 'EXPIRED':
      return 'Expired';
  }
}

export function formatDateTimeDisplay(isoString: string): string {
  const parsed = new Date(isoString);
  if (Number.isNaN(parsed.getTime())) {
    return isoString;
  }
  return new Intl.DateTimeFormat('en-US', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(parsed);
}

export async function handleTeamMutationError(
  error: unknown,
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string | undefined,
  refreshUser: () => Promise<AuthUser | null>,
  fallbackMessage: string,
): Promise<string> {
  const status = getErrorStatus(error);
  if (status === 401) {
    try {
      await refreshUser();
    } catch {
      // AuthContext manages session expiration errors cleanly.
    }
    return 'Your session has expired. Please sign in again.';
  }

  if (status === 403 || status === 404) {
    if (tenantId) {
      void queryClient.invalidateQueries({
        queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
      });
    }
    void queryClient.invalidateQueries({
      queryKey: workspacesQueryOptions(userSub).queryKey,
    });
  }

  if (status === 403) {
    return getErrorMessage(error, 'You do not have permission to perform this team action.');
  }
  if (status === 409) {
    return getErrorMessage(error, 'This action conflicts with the current team state.');
  }
  if (status === 404) {
    return getErrorMessage(error, 'The requested team record could not be found.');
  }
  if (status === 400) {
    return getErrorMessage(error, 'Please review the entered details and try again.');
  }
  return getErrorMessage(error, fallbackMessage);
}
