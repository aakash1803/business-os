import type { CompleteOnboardingRequest } from '@/types/workspace';
import type { Permission, RoleRef, TenantRole, WorkspaceSummary } from '@/types/workspace';

export type TenantMembershipStatus = 'ACTIVE' | 'INVITED' | 'SUSPENDED';

export type TenantInvitationStatus = 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED';

export type ManageableMemberStatus = 'ACTIVE' | 'SUSPENDED';

export interface TenantMember {
  membershipId: string;
  tenantId: string;
  userId: string;
  email: string;
  name: string | null;
  role: TenantRole;
  roles?: RoleRef[];
  status: TenantMembershipStatus;
  createdAt: string;
  updatedAt: string;
  // Sent to the owner only.
  onboardingPending?: boolean | null;
  details?: CompleteOnboardingRequest | null;
}

export interface TenantInvitation {
  invitationId: string;
  tenantId: string;
  email: string;
  role: TenantRole;
  roles?: RoleRef[];
  status: TenantInvitationStatus;
  expiresAt: string;
  invitedByUserId: string;
  acceptedAt: string | null;
  acceptedByUserId: string | null;
  revokedAt: string | null;
  revokedByUserId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateTenantInvitationRequest {
  email: string;
  roleIds: string[];
}

export interface CreateTenantInvitationResponse {
  invitationId: string;
  tenantId: string;
  email: string;
  role: TenantRole;
  roles?: RoleRef[];
  status: TenantInvitationStatus;
  invitationToken: string;
  expiresAt: string;
  invitedByUserId: string;
  createdAt: string;
}

export interface InvitationInspection {
  tenantName: string;
  email: string;
  role: TenantRole;
  roles?: RoleRef[];
  status: TenantInvitationStatus;
  expiresAt: string;
}

export interface AcceptInvitationResponse {
  workspace: WorkspaceSummary;
  membershipId: string;
  membershipStatus: TenantMembershipStatus;
  invitationId: string;
  acceptedAt: string;
}

export interface UpdateTenantMemberRoleRequest {
  role: TenantRole;
}

export interface UpdateTenantMemberStatusRequest {
  status: ManageableMemberStatus;
}

export interface MemberListParams {
  status?: TenantMembershipStatus;
}

export interface InvitationListParams {
  status?: TenantInvitationStatus;
}

/** A role the owner defined, with what it allows. */
export interface StaffRole {
  roleId: string;
  name: string;
  permissions: Permission[];
}
