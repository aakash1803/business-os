package com.businessos.tenant;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service layer for tenant team invitations and membership management.
 */
@Service
@Profile("!test")
public class TenantTeamService {

    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final int MAX_EMAIL_LENGTH = 320;
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Set<TenantRole> OWNER_ONLY = EnumSet.of(TenantRole.OWNER);

    private final TenantService tenantService;
    private final ApplicationEventPublisher events;
    private final StaffRoleService roleService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository tenantMembershipRepository;
    private final TenantInvitationRepository tenantInvitationRepository;
    private final AppUserRepository appUserRepository;
    private final Duration invitationTtl;
    private final Clock clock;
    private final SecureRandom secureRandom;

    @Autowired
    public TenantTeamService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository tenantMembershipRepository,
            TenantInvitationRepository tenantInvitationRepository,
            AppUserRepository appUserRepository,
            @Value("${app.invitations.ttl:PT168H}") Duration invitationTtl,
            ApplicationEventPublisher events,
            StaffRoleService roleService) {
        this(
                tenantService,
                tenantRepository,
                tenantMembershipRepository,
                tenantInvitationRepository,
                appUserRepository,
                invitationTtl,
                Clock.systemUTC(),
                new SecureRandom(),
                events,
                roleService);
    }

    TenantTeamService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository tenantMembershipRepository,
            TenantInvitationRepository tenantInvitationRepository,
            AppUserRepository appUserRepository,
            Duration invitationTtl,
            Clock clock,
            SecureRandom secureRandom,
            ApplicationEventPublisher events,
            StaffRoleService roleService) {
        this.events = events;
        this.roleService = roleService;
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.tenantMembershipRepository = tenantMembershipRepository;
        this.tenantInvitationRepository = tenantInvitationRepository;
        this.appUserRepository = appUserRepository;
        this.invitationTtl = Objects.requireNonNull(invitationTtl, "invitationTtl must not be null");
        if (this.invitationTtl.isZero() || this.invitationTtl.isNegative()) {
            throw new IllegalArgumentException("app.invitations.ttl must be positive");
        }
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom must not be null");
    }

    @Transactional
    public InvitationCreatedResult createInvitation(
            UUID actorUserId, UUID tenantId, String rawEmail, List<UUID> roleIds) {
        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);
        String normalizedEmail = validateAndNormalizeEmail(rawEmail);

        // Always lock Tenant before TenantInvitation/TenantMembership writes to keep lock order uniform.
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        if (tenantMembershipRepository.existsByTenantIdAndStatusAndNormalizedEmail(
                tenantId, TenantMembershipStatus.ACTIVE, normalizedEmail)) {
            throw new ConflictException("User is already an active member of this tenant");
        }

        Instant now = Instant.now(clock);
        Optional<TenantInvitation> existingPending =
                tenantInvitationRepository.findPendingByTenantIdAndEmail(tenantId, normalizedEmail);
        if (existingPending.isPresent()) {
            TenantInvitation pending = existingPending.get();
            if (!pending.getExpiresAt().isAfter(now)) {
                pending.markExpired();
                tenantInvitationRepository.saveAndFlush(pending);
            } else {
                throw new ConflictException(
                        "A pending invitation already exists for " + normalizedEmail);
            }
        }

        Set<StaffRole> roles = roleService.require(tenantId, roleIds);
        String rawToken = generateRawToken();
        String tokenHash = sha256Hex(rawToken);
        Instant expiresAt = now.plus(invitationTtl);

        TenantInvitation invitation = new TenantInvitation(
                tenantId,
                normalizedEmail,
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                tokenHash,
                expiresAt,
                actorUserId);
        invitation.replaceRoles(roles);

        TenantInvitation saved;
        try {
            saved = tenantInvitationRepository.saveAndFlush(invitation);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "A pending invitation already exists for " + normalizedEmail);
        }

        events.publishEvent(new InvitationCreated(saved.getEmail(), rawToken));

        return new InvitationCreatedResult(
                saved.getId(),
                saved.getTenantId(),
                saved.getEmail(),
                saved.getRole(),
                saved.getStatus(),
                rawToken,
                saved.getExpiresAt(),
                saved.getInvitedByUserId(),
                saved.getCreatedAt(),
                RoleRef.of(saved.getRoles()));
    }

    @Transactional(readOnly = true)
    public InvitationInspectionResult inspectInvitation(String rawToken) {
        String normalizedToken = validateRawToken(rawToken);
        String tokenHash = sha256Hex(normalizedToken);

        TenantInvitation invitation = tenantInvitationRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        Tenant tenant = tenantRepository.findById(invitation.getTenantId())
                .filter(candidate -> candidate.getStatus() == TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        Instant now = Instant.now(clock);
        TenantInvitationStatus effectiveStatus = effectiveStatus(invitation, now);

        return new InvitationInspectionResult(
                tenant.getName(),
                invitation.getEmail(),
                invitation.getRole(),
                effectiveStatus,
                invitation.getExpiresAt(),
                RoleRef.of(invitation.getRoles()));
    }

    @Transactional(readOnly = true)
    public List<InvitationSummaryResult> listInvitations(
            UUID actorUserId, UUID tenantId, TenantInvitationStatus statusFilter) {
        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);

        Instant now = Instant.now(clock);
        return tenantInvitationRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(invitation -> toInvitationSummary(invitation, effectiveStatus(invitation, now)))
                .filter(summary -> statusFilter == null || summary.status() == statusFilter)
                .toList();
    }

    /** Open invitations addressed to the signed-in user's verified email, newest first. */
    @Transactional(readOnly = true)
    public List<PendingInvitationResult> listPendingInvitationsForEmail(
            String authenticatedEmail, boolean emailVerified) {
        if (!emailVerified) {
            return List.of();
        }
        return tenantInvitationRepository
                .findAllByEmailAndStatusAndExpiresAtAfterOrderByCreatedAtDesc(
                        validateAuthenticatedEmail(authenticatedEmail),
                        TenantInvitationStatus.PENDING,
                        Instant.now(clock))
                .stream()
                .flatMap(invitation -> tenantRepository.findById(invitation.getTenantId())
                        .filter(tenant -> tenant.getStatus() == TenantStatus.ACTIVE)
                        .map(tenant -> new PendingInvitationResult(
                                invitation.getId(), tenant.getName()))
                        .stream())
                .toList();
    }

    @Transactional
    public InvitationAcceptanceResult acceptInvitation(
            UUID userId, String authenticatedEmail, boolean emailVerified, String rawToken) {
        AppUser user = requireActiveUser(userId);
        String normalizedToken = validateRawToken(rawToken);

        if (!emailVerified) {
            throw new AccessDeniedException(
                    "Authenticated email must be verified before accepting an invitation");
        }
        String normalizedAuthEmail = validateAuthenticatedEmail(authenticatedEmail);

        String tokenHash = sha256Hex(normalizedToken);
        UUID invitedTenantId = tenantInvitationRepository.findTenantIdByTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        // Consistent lock order: active Tenant first, then TenantInvitation row lock.
        Tenant tenant = tenantRepository
                .findByIdAndStatusForUpdate(invitedTenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantInvitation invitation = tenantInvitationRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        return accept(user, normalizedAuthEmail, tenant, invitation);
    }

    /** Accepts an invitation without its link: the verified email proves who it was sent to. */
    @Transactional
    public InvitationAcceptanceResult acceptPendingInvitation(
            UUID userId, String authenticatedEmail, boolean emailVerified, UUID invitationId) {
        AppUser user = requireActiveUser(userId);
        if (!emailVerified) {
            throw new AccessDeniedException(
                    "Authenticated email must be verified before accepting an invitation");
        }
        String normalizedAuthEmail = validateAuthenticatedEmail(authenticatedEmail);

        UUID tenantId = tenantInvitationRepository
                .findTenantIdByIdAndEmail(invitationId, normalizedAuthEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        Tenant tenant = tenantRepository
                .findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        TenantInvitation invitation = tenantInvitationRepository
                .findByIdAndTenantIdForUpdate(invitationId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        return accept(user, normalizedAuthEmail, tenant, invitation);
    }

    private InvitationAcceptanceResult accept(
            AppUser user,
            String normalizedAuthEmail,
            Tenant tenant,
            TenantInvitation invitation) {
        if (!invitation.getEmail().equals(normalizedAuthEmail)) {
            throw new AccessDeniedException(
                    "Authenticated user email does not match the invitation email");
        }

        Instant now = Instant.now(clock);
        switch (invitation.getStatus()) {
            case ACCEPTED -> throw new ConflictException("Invitation has already been accepted");
            case REVOKED -> throw new ConflictException("Invitation has been revoked");
            case EXPIRED -> throw new ConflictException("Invitation has expired");
            case PENDING -> {
                if (!invitation.getExpiresAt().isAfter(now)) {
                    throw new ConflictException("Invitation has expired");
                }
            }
        }

        Optional<TenantMembership> existingMembership =
                tenantMembershipRepository.findByTenantIdAndUserId(tenant.getId(), user.getId());
        TenantMembership membership;
        if (existingMembership.isPresent()) {
            membership = existingMembership.get();
            if (membership.getStatus() == TenantMembershipStatus.ACTIVE) {
                throw new ConflictException("User already has an active membership in this tenant");
            }
            membership.setRole(TenantRole.STAFF);
            membership.setStatus(TenantMembershipStatus.ACTIVE);
        } else {
            membership = new TenantMembership(
                    tenant, user, TenantRole.STAFF, TenantMembershipStatus.ACTIVE);
        }

        membership.requireOnboarding();
        membership.replaceRoles(invitation.getRoles());

        TenantMembership savedMembership;
        try {
            savedMembership = tenantMembershipRepository.saveAndFlush(membership);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("User already has a membership in this tenant");
        }

        invitation.markAccepted(user.getId(), now);
        tenantInvitationRepository.saveAndFlush(invitation);

        WorkspaceDto workspace = new WorkspaceDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getBusinessType(),
                savedMembership.getRole(),
                tenantService.permissionsOf(savedMembership));

        return new InvitationAcceptanceResult(
                workspace,
                savedMembership.getId(),
                savedMembership.getStatus(),
                invitation.getId(),
                invitation.getAcceptedAt());
    }

    @Transactional
    public InvitationSummaryResult revokeInvitation(
            UUID actorUserId, UUID tenantId, UUID invitationId) {
        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);

        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantInvitation invitation = tenantInvitationRepository
                .findByIdAndTenantIdForUpdate(invitationId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        Instant now = Instant.now(clock);
        switch (invitation.getStatus()) {
            case ACCEPTED -> throw new ConflictException("Accepted invitations cannot be revoked");
            case REVOKED -> throw new ConflictException("Invitation has already been revoked");
            case EXPIRED -> throw new ConflictException("Expired invitations cannot be revoked");
            case PENDING -> {
                if (!invitation.getExpiresAt().isAfter(now)) {
                    throw new ConflictException("Expired invitations cannot be revoked");
                }
            }
        }

        invitation.markRevoked(actorUserId, now);
        TenantInvitation saved = tenantInvitationRepository.saveAndFlush(invitation);
        return toInvitationSummary(saved, saved.getStatus());
    }

    @Transactional(readOnly = true)
    public List<TenantMemberResult> listMembers(
            UUID actorUserId, UUID tenantId, TenantMembershipStatus statusFilter) {
        // Personal details are for the owner only; everyone else gets names and roles.
        boolean forOwner =
                tenantService.requireActiveMembership(actorUserId, tenantId) == TenantRole.OWNER;
        return tenantMembershipRepository
                .findAllWithUserByTenantIdAndOptionalStatus(tenantId, statusFilter)
                .stream()
                .map(membership -> toMemberResult(membership, forOwner, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public TenantMemberResult getMember(UUID actorUserId, UUID tenantId, UUID membershipId) {
        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);
        TenantMembership member = tenantMembershipRepository
                .findByIdAndTenantId(membershipId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        return toMemberResult(member, true, true);
    }

    /** Lets the owner correct what an employee entered during onboarding. */
    @Transactional
    public TenantMemberResult updateMemberDetails(
            UUID actorUserId,
            UUID tenantId,
            UUID membershipId,
            CompleteOnboardingRequest details) {
        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);
        TenantMembership member = tenantMembershipRepository
                .findByIdAndTenantIdForUpdate(membershipId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        if (member.getRole() == TenantRole.OWNER) {
            throw new BadRequestException("Owners do not have employee details");
        }
        // Entering them for someone would skip the onboarding they still have to do.
        if (member.getFirstName() == null) {
            throw new ConflictException("This employee has not completed onboarding yet");
        }
        member.saveDetails(details);
        return toMemberResult(member, true, true);
    }

    @Transactional
    public TenantMemberResult updateMemberRole(
            UUID actorUserId, UUID tenantId, UUID membershipId, TenantRole newRole) {
        if (newRole == null) {
            throw new BadRequestException("Target role is required");
        }

        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);

        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantMembership target = tenantMembershipRepository
                .findByIdAndTenantIdForUpdate(membershipId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));

        boolean removingActiveOwner = target.getRole() == TenantRole.OWNER
                && target.getStatus() == TenantMembershipStatus.ACTIVE
                && newRole != TenantRole.OWNER;
        if (removingActiveOwner) {
            ensureNotLastActiveOwner(tenantId, "Cannot demote the last active owner of the tenant");
        }

        target.setRole(newRole);
        if (newRole == TenantRole.STAFF) {
            target.requireOnboarding();
        }
        TenantMembership saved = tenantMembershipRepository.saveAndFlush(target);
        return toMemberResult(saved, false, false);
    }

    @Transactional
    public TenantMemberResult updateMemberRoles(
            UUID actorUserId, UUID tenantId, UUID membershipId, List<UUID> roleIds) {
        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        TenantMembership target = tenantMembershipRepository
                .findByIdAndTenantIdForUpdate(membershipId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));
        if (target.getRole() == TenantRole.OWNER) {
            throw new BadRequestException("The owner already has every permission");
        }
        target.replaceRoles(roleService.require(tenantId, roleIds));
        return toMemberResult(tenantMembershipRepository.saveAndFlush(target), true, false);
    }

    @Transactional
    public TenantMemberResult updateMemberStatus(
            UUID actorUserId,
            UUID tenantId,
            UUID membershipId,
            TenantMembershipStatus newStatus) {
        if (newStatus != TenantMembershipStatus.ACTIVE
                && newStatus != TenantMembershipStatus.SUSPENDED) {
            throw new BadRequestException("Membership status must be ACTIVE or SUSPENDED");
        }

        tenantService.requireActiveMembershipWithRoles(actorUserId, tenantId, OWNER_ONLY);

        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantMembership target = tenantMembershipRepository
                .findByIdAndTenantIdForUpdate(membershipId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership not found"));

        boolean deactivatingActiveOwner = target.getRole() == TenantRole.OWNER
                && target.getStatus() == TenantMembershipStatus.ACTIVE
                && newStatus != TenantMembershipStatus.ACTIVE;
        if (deactivatingActiveOwner) {
            ensureNotLastActiveOwner(
                    tenantId, "Cannot suspend the last active owner of the tenant");
        }

        target.setStatus(newStatus);
        TenantMembership saved = tenantMembershipRepository.saveAndFlush(target);
        if (saved.getStatus() == TenantMembershipStatus.SUSPENDED) {
            events.publishEvent(new MemberSuspended(tenantId, saved.getId()));
        }
        return toMemberResult(saved, false, false);
    }

    private void ensureNotLastActiveOwner(UUID tenantId, String message) {
        long activeOwners = tenantMembershipRepository.countByTenantIdAndRoleAndStatus(
                tenantId, TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        if (activeOwners <= 1) {
            throw new ConflictException(message);
        }
    }

    private AppUser requireActiveUser(UUID userId) {
        if (userId == null) {
            throw new AuthenticationCredentialsNotFoundException(
                    "Authenticated local user principal is required");
        }
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException(
                        "Authenticated local user not found"));
        if (user.getStatus() != AppUserStatus.ACTIVE) {
            throw new AccessDeniedException("User account is not active");
        }
        return user;
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private static String validateAndNormalizeEmail(String rawEmail) {
        if (rawEmail == null) {
            throw new BadRequestException("Email is required");
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.length() > MAX_EMAIL_LENGTH
                || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new BadRequestException("Please provide a valid email address");
        }
        return normalized;
    }

    private static String validateAuthenticatedEmail(String authenticatedEmail) {
        if (authenticatedEmail == null || authenticatedEmail.trim().isEmpty()) {
            throw new AccessDeniedException("Authenticated user email is required");
        }
        return authenticatedEmail.trim().toLowerCase(Locale.ROOT);
    }

    private static String validateRawToken(String rawToken) {
        if (rawToken == null || rawToken.trim().isEmpty()) {
            throw new BadRequestException("Invitation token is required");
        }
        return rawToken.trim();
    }

    private static TenantInvitationStatus effectiveStatus(
            TenantInvitation invitation, Instant now) {
        if (invitation.getStatus() == TenantInvitationStatus.PENDING
                && !invitation.getExpiresAt().isAfter(now)) {
            return TenantInvitationStatus.EXPIRED;
        }
        return invitation.getStatus();
    }

    private static InvitationSummaryResult toInvitationSummary(
            TenantInvitation invitation, TenantInvitationStatus effectiveStatus) {
        return new InvitationSummaryResult(
                invitation.getId(),
                invitation.getTenantId(),
                invitation.getEmail(),
                invitation.getRole(),
                effectiveStatus,
                invitation.getExpiresAt(),
                invitation.getInvitedByUserId(),
                invitation.getAcceptedAt(),
                invitation.getAcceptedByUserId(),
                invitation.getRevokedAt(),
                invitation.getRevokedByUserId(),
                invitation.getCreatedAt(),
                invitation.getUpdatedAt(),
                RoleRef.of(invitation.getRoles()));
    }

    private static TenantMemberResult toMemberResult(
            TenantMembership membership, boolean forOwner, boolean withDetails) {
        AppUser user = membership.getUser();
        return new TenantMemberResult(
                membership.getId(),
                membership.getTenantId(),
                membership.getUserId(),
                user.getEmail(),
                user.getName(),
                membership.getRole(),
                membership.getStatus(),
                membership.getCreatedAt(),
                membership.getUpdatedAt(),
                forOwner ? membership.isOnboardingPending() : null,
                withDetails && membership.getFirstName() != null
                        ? new TenantMemberResponse.Details(
                                membership.getFirstName(),
                                membership.getLastName(),
                                membership.getAddress(),
                                membership.getBlock(),
                                membership.getCity(),
                                membership.getState(),
                                membership.getPincode(),
                                membership.getPhone())
                        : null,
                RoleRef.of(membership.getRoles()));
    }

    public record InvitationCreatedResult(
            UUID invitationId,
            UUID tenantId,
            String email,
            TenantRole role,
            TenantInvitationStatus status,
            String rawToken,
            Instant expiresAt,
            UUID invitedByUserId,
            Instant createdAt,
            List<RoleRef> roles) {}

    public record InvitationInspectionResult(
            String tenantName,
            String email,
            TenantRole role,
            TenantInvitationStatus status,
            Instant expiresAt,
            List<RoleRef> roles) {

        public InvitationInspectionResult(
                String tenantName,
                String email,
                TenantRole role,
                TenantInvitationStatus status,
                Instant expiresAt) {
            this(tenantName, email, role, status, expiresAt, List.of());
        }
    }

    public record InvitationSummaryResult(
            UUID invitationId,
            UUID tenantId,
            String email,
            TenantRole role,
            TenantInvitationStatus status,
            Instant expiresAt,
            UUID invitedByUserId,
            Instant acceptedAt,
            UUID acceptedByUserId,
            Instant revokedAt,
            UUID revokedByUserId,
            Instant createdAt,
            Instant updatedAt,
            List<RoleRef> roles) {}

    public record PendingInvitationResult(UUID invitationId, String tenantName) {}

    public record InvitationAcceptanceResult(
            WorkspaceDto workspace,
            UUID membershipId,
            TenantMembershipStatus membershipStatus,
            UUID invitationId,
            Instant acceptedAt) {}

    public record TenantMemberResult(
            UUID membershipId,
            UUID tenantId,
            UUID userId,
            String email,
            String name,
            TenantRole role,
            TenantMembershipStatus status,
            Instant createdAt,
            Instant updatedAt,
            Boolean onboardingPending,
            TenantMemberResponse.Details details,
            List<RoleRef> roles) {}
}
