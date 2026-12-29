package com.businessos.tenant;

import com.businessos.common.ResourceNotFoundException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business service for tenant onboarding, workspace authorization, profile, and configuration.
 */
@Service
@Profile("!test")
public class TenantService {

    /** Neutral language default initialized for new tenants regardless of region. */
    public static final String DEFAULT_PREFERRED_LANGUAGE = "en";

    /** Neutral timezone default initialized for new tenants regardless of region. */
    public static final String DEFAULT_TIMEZONE = "UTC";

    private static final Set<TenantRole> TENANT_SETTINGS_WRITE_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN);

    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository tenantMembershipRepository;
    private final TenantProfileRepository tenantProfileRepository;
    private final TenantConfigurationRepository tenantConfigurationRepository;
    private final AppUserRepository appUserRepository;

    public TenantService(
            TenantRepository tenantRepository,
            TenantMembershipRepository tenantMembershipRepository,
            TenantProfileRepository tenantProfileRepository,
            TenantConfigurationRepository tenantConfigurationRepository,
            AppUserRepository appUserRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantMembershipRepository = tenantMembershipRepository;
        this.tenantProfileRepository = tenantProfileRepository;
        this.tenantConfigurationRepository = tenantConfigurationRepository;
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
        return new WorkspaceListResponse(workspaces, canCreateBusiness(userId));
    }

    @Transactional
    public WorkspaceDto createTenant(UUID userId, CreateTenantRequest request) {
        AppUser user = requireActiveUser(userId);
        if (!canCreateBusiness(userId)) {
            throw new AccessDeniedException("Team members cannot create a business");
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

        TenantConfiguration defaultConfiguration = new TenantConfiguration(
                savedTenant.getId(),
                DEFAULT_PREFERRED_LANGUAGE,
                DEFAULT_TIMEZONE);
        tenantConfigurationRepository.save(defaultConfiguration);

        return toWorkspaceDto(savedTenant, savedMembership);
    }

    @Transactional(readOnly = true)
    public WorkspaceDto getTenantContext(UUID userId, UUID tenantId) {
        TenantAccess access = requireActiveTenantAndMembership(userId, tenantId);
        return toWorkspaceDto(access.tenant(), access.membership());
    }

    @Transactional(readOnly = true)
    public TenantProfileDto getTenantProfile(UUID userId, UUID tenantId) {
        requireActiveTenantAndMembership(userId, tenantId);
        return tenantProfileRepository.findByTenantId(tenantId)
                .map(TenantService::toTenantProfileDto)
                .orElseGet(() -> emptyTenantProfileDto(tenantId));
    }

    @Transactional
    public TenantProfileDto updateTenantProfile(
            UUID userId,
            UUID tenantId,
            UpdateTenantProfileRequest request) {
        requireActiveTenantMembershipWithRoles(userId, tenantId, TENANT_SETTINGS_WRITE_ROLES);

        TenantProfile profile = tenantProfileRepository.findByTenantId(tenantId)
                .orElseGet(() -> new TenantProfile(tenantId));
        profile.setDescription(trimToNull(request.description()));
        profile.setPhone(trimToNull(request.phone()));
        profile.setEmail(trimToNull(request.email()));
        profile.setWebsite(trimToNull(request.website()));
        profile.setAddressLine1(trimToNull(request.addressLine1()));
        profile.setAddressLine2(trimToNull(request.addressLine2()));
        profile.setCity(trimToNull(request.city()));
        profile.setState(trimToNull(request.state()));
        profile.setPostalCode(trimToNull(request.postalCode()));
        profile.setCountryCode(normalizeCountryCode(request.countryCode()));

        TenantProfile saved = tenantProfileRepository.save(profile);
        return toTenantProfileDto(saved);
    }

    @Transactional(readOnly = true)
    public TenantConfigurationDto getTenantConfiguration(UUID userId, UUID tenantId) {
        requireActiveTenantAndMembership(userId, tenantId);
        return tenantConfigurationRepository.findByTenantId(tenantId)
                .map(TenantService::toTenantConfigurationDto)
                .orElseGet(() -> new TenantConfigurationDto(
                        tenantId,
                        DEFAULT_PREFERRED_LANGUAGE,
                        DEFAULT_TIMEZONE));
    }

    @Transactional
    public TenantConfigurationDto updateTenantConfiguration(
            UUID userId,
            UUID tenantId,
            UpdateTenantConfigurationRequest request) {
        requireActiveTenantMembershipWithRoles(userId, tenantId, TENANT_SETTINGS_WRITE_ROLES);

        String preferredLanguage = request.preferredLanguage().trim();
        String timezone = request.timezone().trim();

        TenantConfiguration configuration = tenantConfigurationRepository.findByTenantId(tenantId)
                .orElseGet(() -> new TenantConfiguration(tenantId, preferredLanguage, timezone));
        configuration.setPreferredLanguage(preferredLanguage);
        configuration.setTimezone(timezone);

        TenantConfiguration saved = tenantConfigurationRepository.save(configuration);
        return toTenantConfigurationDto(saved);
    }

    public TenantRole requireActiveMembership(UUID userId, UUID tenantId) {
        return requireActiveTenantAndMembership(userId, tenantId).membership().getRole();
    }

    public TenantRole requireActiveMembershipWithRoles(
            UUID userId,
            UUID tenantId,
            Set<TenantRole> allowedRoles) {
        return requireActiveTenantMembershipWithRoles(userId, tenantId, allowedRoles)
                .membership()
                .getRole();
    }

    /**
     * A user who belongs to businesses without owning any of them is an employee and cannot create
     * one. Memberships of every status count, so suspending an employee does not lift the limit.
     */
    private boolean canCreateBusiness(UUID userId) {
        List<TenantMembership> memberships = tenantMembershipRepository.findAllByUserId(userId);
        return memberships.isEmpty()
                || memberships.stream().anyMatch(m -> m.getRole() == TenantRole.OWNER);
    }

    private AppUser requireActiveUser(UUID userId) {
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException(
                        "Authenticated local user not found"));
        if (user.getStatus() != AppUserStatus.ACTIVE) {
            throw new AccessDeniedException("User account is not active");
        }
        return user;
    }

    private TenantAccess requireActiveTenantAndMembership(UUID userId, UUID tenantId) {
        requireActiveUser(userId);

        Tenant tenant = tenantRepository.findById(tenantId)
                .filter(candidate -> candidate.getStatus() == TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantMembership membership = tenantMembershipRepository
                .findByTenantIdAndUserId(tenantId, userId)
                .filter(candidate -> candidate.getStatus() == TenantMembershipStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException(
                        "User does not have active membership in this tenant"));

        return new TenantAccess(tenant, membership);
    }

    private TenantAccess requireActiveTenantMembershipWithRoles(
            UUID userId,
            UUID tenantId,
            Set<TenantRole> allowedRoles) {
        TenantAccess access = requireActiveTenantAndMembership(userId, tenantId);
        if (!allowedRoles.contains(access.membership().getRole())) {
            throw new AccessDeniedException(
                    "Insufficient tenant role permissions for this operation");
        }
        return access;
    }

    private static WorkspaceDto toWorkspaceDto(Tenant tenant, TenantMembership membership) {
        return new WorkspaceDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getBusinessType(),
                membership.getRole());
    }

    private static TenantProfileDto toTenantProfileDto(TenantProfile profile) {
        return new TenantProfileDto(
                profile.getTenantId(),
                profile.getDescription(),
                profile.getPhone(),
                profile.getEmail(),
                profile.getWebsite(),
                profile.getAddressLine1(),
                profile.getAddressLine2(),
                profile.getCity(),
                profile.getState(),
                profile.getPostalCode(),
                profile.getCountryCode());
    }

    private static TenantProfileDto emptyTenantProfileDto(UUID tenantId) {
        return new TenantProfileDto(
                tenantId, null, null, null, null, null, null, null, null, null, null);
    }

    private static TenantConfigurationDto toTenantConfigurationDto(
            TenantConfiguration configuration) {
        return new TenantConfigurationDto(
                configuration.getTenantId(),
                configuration.getPreferredLanguage(),
                configuration.getTimezone());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalizeCountryCode(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null ? trimmed.toUpperCase(Locale.ROOT) : null;
    }

    private record TenantAccess(Tenant tenant, TenantMembership membership) {}
}
