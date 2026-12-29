package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantTeamService.InvitationCreatedResult;
import com.businessos.tenant.TenantTeamService.InvitationInspectionResult;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

class TenantTeamServiceUnitTests {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Duration DEFAULT_TTL = Duration.parse("PT168H");

    private final TenantService tenantService = mock(TenantService.class);
    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final TenantMembershipRepository tenantMembershipRepository =
            mock(TenantMembershipRepository.class);
    private final TenantInvitationRepository tenantInvitationRepository =
            mock(TenantInvitationRepository.class);
    private final AppUserRepository appUserRepository = mock(AppUserRepository.class);

    private final TenantTeamService service = new TenantTeamService(
            tenantService,
            tenantRepository,
            tenantMembershipRepository,
            tenantInvitationRepository,
            appUserRepository,
            DEFAULT_TTL,
            Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
            new SecureRandom(),
            event -> {});

    @Test
    void createInvitationGenerates256BitTokenStoresOnlySha256HashAndUses7DayDefaultTtl() {
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = activeTenant(tenantId, "Glow Studio");

        when(tenantService.requireActiveMembershipWithRoles(
                actorId, tenantId, EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN)))
                .thenReturn(TenantRole.OWNER);
        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(tenant));
        when(tenantMembershipRepository.existsByTenantIdAndStatusAndNormalizedEmail(
                tenantId, TenantMembershipStatus.ACTIVE, "staff@example.com"))
                .thenReturn(false);
        when(tenantInvitationRepository.findPendingByTenantIdAndEmail(tenantId, "staff@example.com"))
                .thenReturn(Optional.empty());
        when(tenantInvitationRepository.saveAndFlush(any(TenantInvitation.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        InvitationCreatedResult created = service.createInvitation(
                actorId, tenantId, "  Staff@Example.COM ", TenantRole.STAFF);

        assertThat(created.email()).isEqualTo("staff@example.com");
        assertThat(created.role()).isEqualTo(TenantRole.STAFF);
        assertThat(created.status()).isEqualTo(TenantInvitationStatus.PENDING);
        assertThat(created.expiresAt()).isEqualTo(FIXED_NOW.plus(Duration.ofDays(7)));
        assertThat(Base64.getUrlDecoder().decode(created.rawToken())).hasSize(32);

        ArgumentCaptor<TenantInvitation> savedCaptor =
                ArgumentCaptor.forClass(TenantInvitation.class);
        org.mockito.Mockito.verify(tenantInvitationRepository).saveAndFlush(savedCaptor.capture());
        TenantInvitation persisted = savedCaptor.getValue();
        assertThat(persisted.getTokenHash()).hasSize(64);
        assertThat(persisted.getTokenHash()).isNotEqualTo(created.rawToken());
        assertThat(persisted.getTokenHash()).isEqualTo(TenantTeamService.sha256Hex(created.rawToken()));
    }

    @Test
    void createInvitationRejectsInvalidRolesAndInvalidEmails() {
        UUID actorId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        assertThatThrownBy(() -> service.createInvitation(
                actorId, tenantId, "user@example.com", TenantRole.OWNER))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.createInvitation(
                actorId, tenantId, "user@example.com", TenantRole.ADMIN))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.createInvitation(
                actorId, tenantId, null, TenantRole.STAFF))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.createInvitation(
                actorId, tenantId, "not-an-email", TenantRole.STAFF))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(tenantInvitationRepository);
    }

    @Test
    void inspectInvitationReportsOverduePendingInvitationAsExpiredWithoutMutation() {
        UUID tenantId = UUID.randomUUID();
        UUID inviterId = UUID.randomUUID();
        String rawToken = "test-raw-token-value";
        String tokenHash = TenantTeamService.sha256Hex(rawToken);
        Instant overdueExpiry = FIXED_NOW.minusSeconds(1);

        TenantInvitation overdue = new TenantInvitation(
                tenantId,
                "invitee@example.com",
                TenantRole.MANAGER,
                TenantInvitationStatus.PENDING,
                tokenHash,
                overdueExpiry,
                inviterId);
        Tenant tenant = activeTenant(tenantId, "Horizon Salon");

        when(tenantInvitationRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(overdue));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));

        InvitationInspectionResult result = service.inspectInvitation(rawToken);

        assertThat(result.tenantName()).isEqualTo("Horizon Salon");
        assertThat(result.email()).isEqualTo("invitee@example.com");
        assertThat(result.role()).isEqualTo(TenantRole.MANAGER);
        assertThat(result.status()).isEqualTo(TenantInvitationStatus.EXPIRED);
        assertThat(overdue.getStatus()).isEqualTo(TenantInvitationStatus.PENDING);
    }

    @Test
    void acceptInvitationRequiresVerifiedEmailAndMatchingAddress() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        AppUser user = new AppUser("sub-1", "invitee@example.com", "Invitee", AppUserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", userId);

        String rawToken = "secure-token";
        String tokenHash = TenantTeamService.sha256Hex(rawToken);
        TenantInvitation invitation = new TenantInvitation(
                tenantId,
                "invitee@example.com",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                tokenHash,
                FIXED_NOW.plusSeconds(3600),
                UUID.randomUUID());

        when(appUserRepository.findById(userId)).thenReturn(Optional.of(user));
        when(tenantInvitationRepository.findTenantIdByTokenHash(tokenHash))
                .thenReturn(Optional.of(tenantId));
        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(activeTenant(tenantId, "Horizon Salon")));
        when(tenantInvitationRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(invitation));

        // Unverified email claim rejected
        assertThatThrownBy(() -> service.acceptInvitation(
                userId, "invitee@example.com", false, rawToken))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("verified");

        // Mismatched email rejected
        assertThatThrownBy(() -> service.acceptInvitation(
                userId, "different@example.com", true, rawToken))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not match");

        // Unknown token rejected
        when(tenantInvitationRepository.findTenantIdByTokenHash(eq(TenantTeamService.sha256Hex("unknown"))))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.acceptInvitation(
                userId, "invitee@example.com", true, "unknown"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void adminAndLastOwnerSafeguardsAreEnforcedOnMembershipUpdates() {
        UUID adminId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();

        Tenant tenant = activeTenant(tenantId, "Glow Studio");
        AppUser ownerUser = new AppUser("sub-owner", "owner@example.com", "Owner", AppUserStatus.ACTIVE);
        TenantMembership ownerMembership = new TenantMembership(
                tenant, ownerUser, TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
        ReflectionTestUtils.setField(ownerMembership, "id", targetId);

        when(tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE))
                .thenReturn(Optional.of(tenant));
        when(tenantMembershipRepository.findByIdAndTenantIdForUpdate(targetId, tenantId))
                .thenReturn(Optional.of(ownerMembership));

        // ADMIN cannot modify OWNER or assign OWNER/ADMIN
        when(tenantService.requireActiveMembershipWithRoles(
                adminId, tenantId, EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN)))
                .thenReturn(TenantRole.ADMIN);

        assertThatThrownBy(() -> service.updateMemberRole(adminId, tenantId, targetId, TenantRole.STAFF))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.updateMemberStatus(
                adminId, tenantId, targetId, TenantMembershipStatus.SUSPENDED))
                .isInstanceOf(AccessDeniedException.class);

        AppUser staffUser = new AppUser("sub-staff", "staff@example.com", "Staff", AppUserStatus.ACTIVE);
        TenantMembership staffMembership = new TenantMembership(
                tenant, staffUser, TenantRole.STAFF, TenantMembershipStatus.ACTIVE);
        UUID staffMembershipId = UUID.randomUUID();
        ReflectionTestUtils.setField(staffMembership, "id", staffMembershipId);
        when(tenantMembershipRepository.findByIdAndTenantIdForUpdate(staffMembershipId, tenantId))
                .thenReturn(Optional.of(staffMembership));

        assertThatThrownBy(() -> service.updateMemberRole(
                adminId, tenantId, staffMembershipId, TenantRole.ADMIN))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.updateMemberRole(
                adminId, tenantId, staffMembershipId, TenantRole.OWNER))
                .isInstanceOf(AccessDeniedException.class);

        // Last active OWNER cannot self-demote or self-suspend
        when(tenantService.requireActiveMembershipWithRoles(
                ownerId, tenantId, EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN)))
                .thenReturn(TenantRole.OWNER);
        when(tenantMembershipRepository.countByTenantIdAndRoleAndStatus(
                tenantId, TenantRole.OWNER, TenantMembershipStatus.ACTIVE))
                .thenReturn(1L);

        assertThatThrownBy(() -> service.updateMemberRole(
                ownerId, tenantId, targetId, TenantRole.ADMIN))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("last active owner");
        assertThatThrownBy(() -> service.updateMemberStatus(
                ownerId, tenantId, targetId, TenantMembershipStatus.SUSPENDED))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("last active owner");
    }

    private static Tenant activeTenant(UUID tenantId, String name) {
        Tenant tenant = new Tenant(name, BusinessType.SALON, TenantStatus.ACTIVE);
        ReflectionTestUtils.setField(tenant, "id", tenantId);
        return tenant;
    }
}
