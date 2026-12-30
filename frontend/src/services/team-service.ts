import type { CompleteOnboardingRequest } from '@/types/workspace';
import { apiFetch } from '@/services/api-client';
import type {
  AcceptInvitationResponse,
  CreateTenantInvitationRequest,
  CreateTenantInvitationResponse,
  InvitationInspection,
  InvitationListParams,
  MemberListParams,
  StaffRole,
  TenantInvitation,
  TenantMember,
  UpdateTenantMemberRoleRequest,
  UpdateTenantMemberStatusRequest,
} from '@/types/team';

function tenantTeamBase(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}`;
}

export function listTenantMembers(
  tenantId: string,
  params: MemberListParams = {},
): Promise<TenantMember[]> {
  const query = new URLSearchParams();
  if (params.status) {
    query.set('status', params.status);
  }
  const queryString = query.toString();
  const base = `${tenantTeamBase(tenantId)}/members`;
  return apiFetch<TenantMember[]>(queryString.length > 0 ? `${base}?${queryString}` : base);
}

export function updateTenantMemberRole(
  tenantId: string,
  membershipId: string,
  input: UpdateTenantMemberRoleRequest,
): Promise<TenantMember> {
  return apiFetch<TenantMember>(
    `${tenantTeamBase(tenantId)}/members/${encodeURIComponent(membershipId)}/role`,
    {
      method: 'PATCH',
      body: JSON.stringify({ role: input.role }),
    },
  );
}

export function updateTenantMemberStatus(
  tenantId: string,
  membershipId: string,
  input: UpdateTenantMemberStatusRequest,
): Promise<TenantMember> {
  return apiFetch<TenantMember>(
    `${tenantTeamBase(tenantId)}/members/${encodeURIComponent(membershipId)}/status`,
    {
      method: 'PATCH',
      body: JSON.stringify({ status: input.status }),
    },
  );
}

export function listTenantInvitations(
  tenantId: string,
  params: InvitationListParams = {},
): Promise<TenantInvitation[]> {
  const query = new URLSearchParams();
  if (params.status) {
    query.set('status', params.status);
  }
  const queryString = query.toString();
  const base = `${tenantTeamBase(tenantId)}/invitations`;
  return apiFetch<TenantInvitation[]>(queryString.length > 0 ? `${base}?${queryString}` : base);
}

export function createTenantInvitation(
  tenantId: string,
  input: CreateTenantInvitationRequest,
): Promise<CreateTenantInvitationResponse> {
  return apiFetch<CreateTenantInvitationResponse>(`${tenantTeamBase(tenantId)}/invitations`, {
    method: 'POST',
    body: JSON.stringify({
      email: input.email,
      roleIds: input.roleIds,
    }),
  });
}

export function revokeTenantInvitation(
  tenantId: string,
  invitationId: string,
): Promise<TenantInvitation> {
  return apiFetch<TenantInvitation>(
    `${tenantTeamBase(tenantId)}/invitations/${encodeURIComponent(invitationId)}/revoke`,
    {
      method: 'POST',
    },
  );
}

export function inspectInvitation(token: string): Promise<InvitationInspection> {
  return apiFetch<InvitationInspection>('/api/invitations/inspect', {
    method: 'POST',
    body: JSON.stringify({ token }),
  });
}

export interface PendingInvitation {
  invitationId: string;
  tenantName: string;
}

export function getPendingInvitations(): Promise<PendingInvitation[]> {
  return apiFetch<PendingInvitation[]>('/api/invitations/pending');
}

export function acceptPendingInvitation(invitationId: string): Promise<AcceptInvitationResponse> {
  return apiFetch<AcceptInvitationResponse>(
    `/api/invitations/${encodeURIComponent(invitationId)}/accept`,
    { method: 'POST' },
  );
}

export function getTeamMember(tenantId: string, membershipId: string): Promise<TenantMember> {
  return apiFetch<TenantMember>(
    `/api/tenants/${encodeURIComponent(tenantId)}/members/${encodeURIComponent(membershipId)}`,
  );
}

export function updateTeamMemberDetails(
  tenantId: string,
  membershipId: string,
  details: CompleteOnboardingRequest,
): Promise<TenantMember> {
  return apiFetch<TenantMember>(
    `/api/tenants/${encodeURIComponent(tenantId)}/members/${encodeURIComponent(membershipId)}/details`,
    { method: 'PUT', body: JSON.stringify(details) },
  );
}

export function acceptInvitation(token: string): Promise<AcceptInvitationResponse> {
  return apiFetch<AcceptInvitationResponse>('/api/invitations/accept', {
    method: 'POST',
    body: JSON.stringify({ token }),
  });
}

export function updateTenantMemberRoles(
  tenantId: string,
  membershipId: string,
  roleIds: string[],
): Promise<TenantMember> {
  return apiFetch<TenantMember>(
    `${tenantTeamBase(tenantId)}/members/${encodeURIComponent(membershipId)}/roles`,
    { method: 'PUT', body: JSON.stringify({ roleIds }) },
  );
}

export function listStaffRoles(tenantId: string): Promise<StaffRole[]> {
  return apiFetch<StaffRole[]>(`${tenantTeamBase(tenantId)}/roles`);
}

/** Creates the role when it has no id yet. */
export function saveStaffRole(
  tenantId: string,
  role: Omit<StaffRole, 'roleId'> & { roleId?: string },
): Promise<StaffRole> {
  const base = `${tenantTeamBase(tenantId)}/roles`;
  return apiFetch<StaffRole>(
    role.roleId ? `${base}/${encodeURIComponent(role.roleId)}` : base,
    {
      method: role.roleId ? 'PUT' : 'POST',
      body: JSON.stringify({ name: role.name, permissions: role.permissions }),
    },
  );
}

export function deleteStaffRole(tenantId: string, roleId: string): Promise<void> {
  return apiFetch<void>(`${tenantTeamBase(tenantId)}/roles/${encodeURIComponent(roleId)}`, {
    method: 'DELETE',
  });
}
