package com.businessos.tenant;

import com.businessos.common.ResourceNotFoundException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business service for tenant workspace listing, onboarding creation, and membership validation.
 */
@Service
@Profile("!test")
public class TenantService {

    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository tenantMembershipRepository;
    private final AppUserRepository appUserRepository;

    public TenantService(
            TenantRepository tenantRepository,
            TenantMembershipRepository tenantMembershipRepository,
            AppUserRepository appUserRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantMembershipRepository = tenantMembershipRepository;
        this.appUserRepository = appUserRepository;
    }

    @Transactional(readOnly = true)
    public WorkspaceListResponse listWorkspaces(UUID userId) {
        List<WorkspaceDto> workspaces = tenantMembershipRepository
                .findAllByUserIdAndStatusAndTenantStatus(
                        userId,
                        TenantMembershipStatus.ACTIVE,
                        TenantStatus.ACTIVE)
                .stream()
                .map(membership -> toWorkspaceDto(membership.getTenant(), membership))
                .toList();
        return new WorkspaceListResponse(workspaces);
    }

    @Transactional
    public WorkspaceDto createTenant(UUID userId, CreateTenantRequest request) {
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException(
                        "Authenticated local user not found"));
        if (user.getStatus() != AppUserStatus.ACTIVE) {
            throw new AccessDeniedException("User account is not active");
        }

        Tenant tenant = new Tenant(
                request.name().trim(),
                request.businessType(),
                TenantStatus.ACTIVE);
        Tenant savedTenant = tenantRepository.save(tenant);

        TenantMembership membership = new TenantMembership(
                savedTenant,
                user,
                TenantRole.OWNER,
                TenantMembershipStatus.ACTIVE);
        TenantMembership savedMembership = tenantMembershipRepository.save(membership);

        return toWorkspaceDto(savedTenant, savedMembership);
    }

    @Transactional(readOnly = true)
    public WorkspaceDto getTenantContext(UUID userId, UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .filter(candidate -> candidate.getStatus() == TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantMembership membership = tenantMembershipRepository
                .findByTenantIdAndUserId(tenantId, userId)
                .filter(candidate -> candidate.getStatus() == TenantMembershipStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException(
                        "User does not have active membership in this tenant"));

        return toWorkspaceDto(tenant, membership);
    }

    private static WorkspaceDto toWorkspaceDto(Tenant tenant, TenantMembership membership) {
        return new WorkspaceDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getBusinessType(),
                membership.getRole());
    }
}
