package com.businessos.tenant;

import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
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

    private static final Set<TenantRole> TENANT_SETTINGS_ROLES =
            EnumSet.of(TenantRole.OWNER);

    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository tenantMembershipRepository;
    private final TenantProfileRepository tenantProfileRepository;
    private final TenantConfigurationRepository tenantConfigurationRepository;
    private final AppUserRepository appUserRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final StaffRoleRepository roleRepository;
    private final boolean subscriptionRequired;

    public TenantService(
            TenantRepository tenantRepository,
            TenantMembershipRepository tenantMembershipRepository,
            TenantProfileRepository tenantProfileRepository,
            TenantConfigurationRepository tenantConfigurationRepository,
            AppUserRepository appUserRepository,
            TenantSubscriptionRepository subscriptionRepository,
            StaffRoleRepository roleRepository,
            @Value("${app.billing.required:true}") boolean subscriptionRequired) {
        this.tenantRepository = tenantRepository;
        this.tenantMembershipRepository = tenantMembershipRepository;
        this.tenantProfileRepository = tenantProfileRepository;
        this.tenantConfigurationRepository = tenantConfigurationRepository;
        this.appUserRepository = appUserRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.roleRepository = roleRepository;
        this.subscriptionRequired = subscriptionRequired;
    }

    @Transactional(readOnly = true)
    public WorkspaceListResponse listWorkspaces(UUID userId) {
        List<TenantMembership> memberships = tenantMembershipRepository
                .findAllByUserIdAndStatusAndTenantStatus(
                        userId,
                        TenantMembershipStatus.ACTIVE,
                        TenantStatus.ACTIVE);
        List<WorkspaceDto> workspaces = memberships.stream()
                .map(membership -> toWorkspaceDto(membership.getTenant(), membership))
                .toList();
        return new WorkspaceListResponse(
                workspaces,
                !subscriptionRequired || subscriptionRepository.existsByUserIdAndTenantIdIsNull(userId),
                inactiveTenantIds(workspaces),
                memberships.stream()
                        .filter(TenantMembership::isOnboardingPending)
                        .map(TenantMembership::getTenantId)
                        .toList());
    }

    @Transactional
    public WorkspaceDto createTenant(UUID userId, CreateTenantRequest request) {
        AppUser user = requireActiveUser(userId);
        TenantSubscription subscription = subscriptionRepository
                .findUnusedForUpdate(userId, Instant.now())
                .orElse(null);
        if (subscriptionRequired && subscription == null) {
            throw new AccessDeniedException("Pay or enter a referral code to create a business");
        }

        Tenant tenant = new Tenant(
                request.name().trim(),
                request.businessType(),
                TenantStatus.ACTIVE);
        Tenant savedTenant = tenantRepository.save(tenant);
        if (subscription != null) {
            subscription.assignTo(savedTenant.getId());
        }

        TenantMembership membership = new TenantMembership(
                savedTenant,
                user,
                TenantRole.OWNER,
                TenantMembershipStatus.ACTIVE);
        TenantMembership savedMembership = tenantMembershipRepository.save(membership);

        if (request.ownerName() != null) {
            tenantProfileRepository.save(ownerProfile(savedTenant.getId(), request));
        }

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

    /**
     * Read-only for every member. An employee's details come from their onboarding, an owner's from
     * what they entered when creating the business.
     */
    @Transactional(readOnly = true)
    public MyProfileResponse getMyProfile(UUID userId, UUID tenantId) {
        TenantMembership membership = requireActiveTenantAndMembership(userId, tenantId).membership();
        AppUser user = membership.getUser();
        boolean owner = membership.getRole() == TenantRole.OWNER;
        TenantProfile business =
                owner ? tenantProfileRepository.findByTenantId(tenantId).orElse(null) : null;

        String fullName = null;
        if (business != null) {
            fullName = business.getOwnerName();
        } else if (membership.getFirstName() != null) {
            fullName = membership.getFirstName() + " " + membership.getLastName();
        }
        if (fullName == null) {
            fullName = user.getName() != null ? user.getName() : user.getEmail();
        }

        return new MyProfileResponse(
                membership.getId(),
                fullName,
                user.getEmail(),
                membership.getRole(),
                RoleRef.of(membership.getRoles()),
                business != null ? business.getPhone() : membership.getPhone(),
                business != null ? business.getAddressLine1() : membership.getAddress(),
                business != null ? business.getCity() : membership.getCity(),
                business != null ? business.getState() : membership.getState(),
                business != null ? business.getPostalCode() : null,
                membership.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public TenantProfileDto getTenantProfile(UUID userId, UUID tenantId) {
        requireActiveTenantMembershipWithRoles(userId, tenantId, TENANT_SETTINGS_ROLES);
        return tenantProfileRepository.findByTenantId(tenantId)
                .map(TenantService::toTenantProfileDto)
                .orElseGet(() -> emptyTenantProfileDto(tenantId));
    }

    @Transactional
    public TenantProfileDto updateTenantProfile(
            UUID userId,
            UUID tenantId,
            UpdateTenantProfileRequest request) {
        requireActiveTenantMembershipWithRoles(userId, tenantId, TENANT_SETTINGS_ROLES);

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
        requireActiveTenantMembershipWithRoles(userId, tenantId, TENANT_SETTINGS_ROLES);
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
        requireActiveTenantMembershipWithRoles(userId, tenantId, TENANT_SETTINGS_ROLES);

        String preferredLanguage = request.preferredLanguage().trim();
        String timezone = request.timezone().trim();

        TenantConfiguration configuration = tenantConfigurationRepository.findByTenantId(tenantId)
                .orElseGet(() -> new TenantConfiguration(tenantId, preferredLanguage, timezone));
        configuration.setPreferredLanguage(preferredLanguage);
        configuration.setTimezone(timezone);

        TenantConfiguration saved = tenantConfigurationRepository.save(configuration);
        return toTenantConfigurationDto(saved);
    }

    /** The one business action open to a member whose onboarding is still pending. */
    @Transactional
    public void completeOnboarding(UUID userId, UUID tenantId, CompleteOnboardingRequest request) {
        TenantMembership membership = requireMembership(userId, tenantId).membership();
        if (!membership.isOnboardingPending()) {
            throw new ConflictException("Onboarding is already complete");
        }
        membership.saveDetails(request);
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

    /** Fails unless this member is the owner or one of their roles grants the permission. */
    public void requirePermission(UUID userId, UUID tenantId, Permission permission) {
        if (!hasPermission(userId, tenantId, permission)) {
            throw new AccessDeniedException("You do not have permission for this");
        }
    }

    /** Also fails for someone who is not an active member at all. */
    public boolean hasPermission(UUID userId, UUID tenantId, Permission permission) {
        return permissionsOf(requireActiveTenantAndMembership(userId, tenantId).membership())
                .contains(permission);
    }

    Set<Permission> permissionsOf(TenantMembership membership) {
        if (membership.getRole() == TenantRole.OWNER) {
            return EnumSet.allOf(Permission.class);
        }
        Set<Permission> granted = EnumSet.noneOf(Permission.class);
        granted.addAll(roleRepository.findPermissionsOfMember(membership.getId()));
        // Leads cannot be shared out by someone who cannot see them.
        if (granted.contains(Permission.LEADS_MANAGE)) {
            granted.add(Permission.LEADS_VIEW_ALL);
        }
        return granted;
    }

    private List<UUID> inactiveTenantIds(List<WorkspaceDto> workspaces) {
        if (!subscriptionRequired || workspaces.isEmpty()) {
            return List.of();
        }
        List<UUID> tenantIds = workspaces.stream().map(WorkspaceDto::tenantId).toList();
        Set<UUID> subscribed =
                subscriptionRepository.findSubscribedTenantIds(tenantIds, Instant.now());
        return tenantIds.stream().filter(id -> !subscribed.contains(id)).toList();
    }

    AppUser requireActiveUser(UUID userId) {
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException(
                        "Authenticated local user not found"));
        if (user.getStatus() != AppUserStatus.ACTIVE) {
            throw new AccessDeniedException("User account is not active");
        }
        return user;
    }

    private TenantAccess requireActiveTenantAndMembership(UUID userId, UUID tenantId) {
        TenantAccess access = requireMembership(userId, tenantId);
        if (access.membership().isOnboardingPending()) {
            throw new AccessDeniedException("Complete your onboarding to use this business");
        }
        return access;
    }

    private TenantAccess requireMembership(UUID userId, UUID tenantId) {
        requireActiveUser(userId);

        Tenant tenant = tenantRepository.findById(tenantId)
                .filter(candidate -> candidate.getStatus() == TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantMembership membership = tenantMembershipRepository
                .findByTenantIdAndUserId(tenantId, userId)
                .filter(candidate -> candidate.getStatus() == TenantMembershipStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException(
                        "User does not have active membership in this tenant"));

        if (subscriptionRequired && subscriptionRepository
                .findSubscribedTenantIds(List.of(tenantId), Instant.now())
                .isEmpty()) {
            throw new AccessDeniedException("This business does not have an active subscription");
        }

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

    private WorkspaceDto toWorkspaceDto(Tenant tenant, TenantMembership membership) {
        return new WorkspaceDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getBusinessType(),
                membership.getRole(),
                permissionsOf(membership));
    }

    private static TenantProfile ownerProfile(UUID tenantId, CreateTenantRequest request) {
        TenantProfile profile = new TenantProfile(tenantId);
        profile.setOwnerName(request.ownerName());
        profile.setPhone(request.mobileNumber());
        profile.setAddressLine1(request.address());
        profile.setCity(request.city());
        profile.setState(request.state());
        profile.setPostalCode(request.pincode());
        profile.setCountryCode("IN");
        profile.setGstNumber(request.gstNumber());
        profile.setPanNumber(request.panNumber());
        String aadhaar = request.aadhaarNumber();
        profile.setAadhaarLast4(aadhaar == null ? null : aadhaar.substring(aadhaar.length() - 4));
        return profile;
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
