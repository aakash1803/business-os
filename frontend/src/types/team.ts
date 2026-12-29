import type { TenantRole, WorkspaceSummary } from '@/types/workspace';

export type TenantMembershipStatus = 'ACTIVE' | 'INVITED' | 'SUSPENDED';

export type TenantInvitationStatus = 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED';

export type InvitableTenantRole = 'MANAGER' | 'STAFF';

export type ManageableMemberStatus = 'ACTIVE' | 'SUSPENDED';

export interface TenantMember {
  membershipId: string;
  tenantId: string;
  userId: string;
  email: string;
  name: string | null;
  role: TenantRole;
  status: TenantMembershipStatus;
  createdAt: string;
  updatedAt: string;
  // Sent to the owner only.
  onboardingPending?: boolean | null;
  details?: {
    firstName: string;
    lastName: string;
    address: string;
    city: string;
    state: string;
    phone: string;
  } | null;
}

export interface TenantInvitation {
  invitationId: string;
  tenantId: string;
  email: string;
  role: TenantRole;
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
  role: InvitableTenantRole;
}

export interface CreateTenantInvitationResponse {
  invitationId: string;
  tenantId: string;
  email: string;
  role: TenantRole;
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
