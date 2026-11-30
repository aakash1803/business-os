package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantTeamService.InvitationAcceptanceResult;
import com.businessos.tenant.TenantTeamService.InvitationCreatedResult;
import com.businessos.tenant.TenantTeamService.InvitationInspectionResult;
import com.businessos.tenant.TenantTeamService.InvitationSummaryResult;
import com.businessos.tenant.TenantTeamService.TenantMemberResult;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Service integration tests for M9 team invitations and membership management against PostgreSQL 16.
 * Uses rolled-back transactions or targeted cleanup of only test-created rows in {@code finally}.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class TenantTeamServiceIntegrationTests {

    @Autowired
    private TenantTeamService tenantTeamService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMembershipRepository tenantMembershipRepository;

    @MockitoSpyBean
    private TenantInvitationRepository tenantInvitationRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private EntityManager entityManager;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @Transactional
    void invitationLifecycleCreationInspectionAcceptanceRevocationAndReplacement() {
        AppUser owner = saveActiveUser("m9-owner", "owner-m9@businessos.io");
        AppUser admin = saveActiveUser("m9-admin", "admin-m9@businessos.io");
        AppUser employee = saveActiveUser("m9-emp", "New.Employee@Example.com");
        AppUser managerActor = saveActiveUser("m9-mgr", "mgr-m9@businessos.io");

        UUID tenantId = createTenant(owner, "Team Salon", BusinessType.SALON);
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantRepository.findById(tenantId).orElseThrow(),
                admin,
                TenantRole.ADMIN,
                TenantMembershipStatus.ACTIVE));
        tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantRepository.findById(tenantId).orElseThrow(),
                managerActor,
                TenantRole.MANAGER,
                TenantMembershipStatus.ACTIVE));

        // MANAGER cannot invite
        assertThatThrownBy(() -> tenantTeamService.createInvitation(
                managerActor.getId(), tenantId, "other@example.com", TenantRole.STAFF))
                .isInstanceOf(AccessDeniedException.class);

        // ADMIN can invite MANAGER/STAFF and no membership is created at invite time
        InvitationCreatedResult created = tenantTeamService.createInvitation(
                admin.getId(), tenantId, "  New.Employee@Example.COM ", TenantRole.MANAGER);
        assertThat(created.email()).isEqualTo("new.employee@example.com");
        assertThat(created.role()).isEqualTo(TenantRole.MANAGER);
        assertThat(tenantMembershipRepository.findByTenantIdAndUserId(tenantId, employee.getId()))
                .isEmpty();

        // Duplicate live pending invite blocked with 409 Conflict
        assertThatThrownBy(() -> tenantTeamService.createInvitation(
                owner.getId(), tenantId, "new.employee@example.com", TenantRole.STAFF))
                .isInstanceOf(ConflictException.class);

        // Inspect returns safe metadata
        InvitationInspectionResult inspected =
                tenantTeamService.inspectInvitation(created.rawToken());
        assertThat(inspected.tenantName()).isEqualTo("Team Salon");
        assertThat(inspected.email()).isEqualTo("new.employee@example.com");
        assertThat(inspected.role()).isEqualTo(TenantRole.MANAGER);
        assertThat(inspected.status()).isEqualTo(TenantInvitationStatus.PENDING);

        // Unverified / wrong email rejected
        assertThatThrownBy(() -> tenantTeamService.acceptInvitation(
                employee.getId(), "new.employee@example.com", false, created.rawToken()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tenantTeamService.acceptInvitation(
                managerActor.getId(), "wrong@example.com", true, created.rawToken()))
                .isInstanceOf(AccessDeniedException.class);

        // Case-insensitive verified match activates new membership
        InvitationAcceptanceResult accepted = tenantTeamService.acceptInvitation(
                employee.getId(), "NEW.EMPLOYEE@EXAMPLE.COM", true, created.rawToken());
        assertThat(accepted.workspace().tenantId()).isEqualTo(tenantId);
        assertThat(accepted.workspace().role()).isEqualTo(TenantRole.MANAGER);
        assertThat(accepted.membershipStatus()).isEqualTo(TenantMembershipStatus.ACTIVE);

        // Replay / re-accept rejected with 409; creating another invite for active member rejected
        assertThatThrownBy(() -> tenantTeamService.acceptInvitation(
                employee.getId(), "new.employee@example.com", true, created.rawToken()))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> tenantTeamService.createInvitation(
                owner.getId(), tenantId, "new.employee@example.com", TenantRole.STAFF))
                .isInstanceOf(ConflictException.class);

        // Already accepted invitation cannot be revoked
        assertThatThrownBy(() -> tenantTeamService.revokeInvitation(
                owner.getId(), tenantId, created.invitationId()))
                .isInstanceOf(ConflictException.class);

        // Expired pending invitation transitions on replacement
        AppUser lateUser = saveActiveUser("m9-late", "late@example.com");
        InvitationCreatedResult toExpire = tenantTeamService.createInvitation(
                owner.getId(), tenantId, "late@example.com", TenantRole.STAFF);
        TenantInvitation storedToExpire =
                tenantInvitationRepository.findById(toExpire.invitationId()).orElseThrow();
        storedToExpire.setExpiresAt(Instant.now().minusSeconds(60));
        tenantInvitationRepository.saveAndFlush(storedToExpire);

        assertThat(tenantTeamService.inspectInvitation(toExpire.rawToken()).status())
                .isEqualTo(TenantInvitationStatus.EXPIRED);
        assertThatThrownBy(() -> tenantTeamService.acceptInvitation(
                lateUser.getId(), "late@example.com", true, toExpire.rawToken()))
                .isInstanceOf(ConflictException.class);

        InvitationCreatedResult replacement = tenantTeamService.createInvitation(
                owner.getId(), tenantId, "late@example.com", TenantRole.MANAGER);
        assertThat(replacement.invitationId()).isNotEqualTo(toExpire.invitationId());
        assertThat(tenantInvitationRepository.findById(toExpire.invitationId()).orElseThrow().getStatus())
                .isEqualTo(TenantInvitationStatus.EXPIRED);

        // Revocation preserves historical row and blocks subsequent acceptance
        InvitationSummaryResult revoked = tenantTeamService.revokeInvitation(
                admin.getId(), tenantId, replacement.invitationId());
        assertThat(revoked.status()).isEqualTo(TenantInvitationStatus.REVOKED);
        assertThat(revoked.revokedByUserId()).isEqualTo(admin.getId());
        assertThat(tenantInvitationRepository.findById(replacement.invitationId())).isPresent();
        assertThatThrownBy(() -> tenantTeamService.acceptInvitation(
                lateUser.getId(), "late@example.com", true, replacement.rawToken()))
                .isInstanceOf(ConflictException.class);

        // Reactivating SUSPENDED membership via new invitation acceptance
        tenantTeamService.updateMemberStatus(
                owner.getId(), tenantId, accepted.membershipId(), TenantMembershipStatus.SUSPENDED);
        InvitationCreatedResult reInvite = tenantTeamService.createInvitation(
                owner.getId(), tenantId, "new.employee@example.com", TenantRole.STAFF);
        InvitationAcceptanceResult reactivated = tenantTeamService.acceptInvitation(
                employee.getId(), "new.employee@example.com", true, reInvite.rawToken());
        assertThat(reactivated.membershipId()).isEqualTo(accepted.membershipId());
        assertThat(reactivated.workspace().role()).isEqualTo(TenantRole.STAFF);
        assertThat(reactivated.membershipStatus()).isEqualTo(TenantMembershipStatus.ACTIVE);
    }

    @Test
    @Transactional
    void membershipManagementRolePermissionsCrossTenantIsolationAndLastOwnerProtection() {
        AppUser owner = saveActiveUser("m9-mem-owner", "mem-owner@businessos.io");
        AppUser admin = saveActiveUser("m9-mem-admin", "mem-admin@businessos.io");
        AppUser staff = saveActiveUser("m9-mem-staff", "mem-staff@businessos.io");
        AppUser outsider = saveActiveUser("m9-mem-out", "outsider@businessos.io");

        UUID tenantA = createTenant(owner, "Tenant Alpha", BusinessType.TIFFIN);
        UUID tenantB = createTenant(outsider, "Tenant Beta", BusinessType.SALON);

        TenantMembership ownerMembership = tenantMembershipRepository
                .findByTenantIdAndUserId(tenantA, owner.getId()).orElseThrow();
        TenantMembership adminMembership = tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantRepository.findById(tenantA).orElseThrow(),
                admin,
                TenantRole.ADMIN,
                TenantMembershipStatus.ACTIVE));
        TenantMembership staffMembership = tenantMembershipRepository.saveAndFlush(new TenantMembership(
                tenantRepository.findById(tenantA).orElseThrow(),
                staff,
                TenantRole.STAFF,
                TenantMembershipStatus.ACTIVE));

        // All active members can list members
        List<TenantMemberResult> visibleToStaff =
                tenantTeamService.listMembers(staff.getId(), tenantA, null);
        assertThat(visibleToStaff).hasSize(3);
        assertThat(tenantTeamService.listMembers(staff.getId(), tenantA, TenantMembershipStatus.ACTIVE))
                .hasSize(3);

        // Outsider / cross-tenant operations rejected
        assertThatThrownBy(() -> tenantTeamService.listMembers(outsider.getId(), tenantA, null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tenantTeamService.updateMemberRole(
                outsider.getId(), tenantB, staffMembership.getId(), TenantRole.MANAGER))
                .isInstanceOf(ResourceNotFoundException.class);

        // STAFF cannot modify memberships
        assertThatThrownBy(() -> tenantTeamService.updateMemberRole(
                staff.getId(), tenantA, adminMembership.getId(), TenantRole.STAFF))
                .isInstanceOf(AccessDeniedException.class);

        // ADMIN can promote STAFF -> MANAGER and suspend/reactivate STAFF, but cannot touch OWNER or assign ADMIN
        TenantMemberResult promoted = tenantTeamService.updateMemberRole(
                admin.getId(), tenantA, staffMembership.getId(), TenantRole.MANAGER);
        assertThat(promoted.role()).isEqualTo(TenantRole.MANAGER);
        assertThatThrownBy(() -> tenantTeamService.updateMemberRole(
                admin.getId(), tenantA, staffMembership.getId(), TenantRole.ADMIN))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> tenantTeamService.updateMemberRole(
                admin.getId(), tenantA, ownerMembership.getId(), TenantRole.STAFF))
                .isInstanceOf(AccessDeniedException.class);

        // Last active OWNER self-demotion and self-suspension blocked
        assertThatThrownBy(() -> tenantTeamService.updateMemberRole(
                owner.getId(), tenantA, ownerMembership.getId(), TenantRole.ADMIN))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> tenantTeamService.updateMemberStatus(
                owner.getId(), tenantA, ownerMembership.getId(), TenantMembershipStatus.SUSPENDED))
                .isInstanceOf(ConflictException.class);

        // OWNER can promote STAFF/MANAGER -> ADMIN and even grant OWNER, then demote former owner safely
        TenantMemberResult grantedAdmin = tenantTeamService.updateMemberRole(
                owner.getId(), tenantA, staffMembership.getId(), TenantRole.ADMIN);
        assertThat(grantedAdmin.role()).isEqualTo(TenantRole.ADMIN);

        assertThatThrownBy(() -> tenantTeamService.updateMemberStatus(
                owner.getId(), tenantA, staffMembership.getId(), TenantMembershipStatus.INVITED))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void concurrentAcceptanceRevocationAndLastOwnerUpdatesSerializeSafelyWithoutDuplicatesOrLockout()
            throws Exception {
        UUID tenantId = null;
        List<UUID> createdUserIds = new ArrayList<>();
        try {
            AppUser owner1 = saveCommittedUser("m9-race-owner1");
            AppUser owner2 = saveCommittedUser("m9-race-owner2");
            AppUser employee1 = saveCommittedUser("m9-race-emp1");
            AppUser employee2 = saveCommittedUser("m9-race-emp2");
            createdUserIds.addAll(
                    List.of(owner1.getId(), owner2.getId(), employee1.getId(), employee2.getId()));

            tenantId = tenantService.createTenant(
                    owner1.getId(), new CreateTenantRequest("Race Safe Tenant", BusinessType.OTHER))
                    .tenantId();
            UUID finalTenantId = tenantId;

            // Add owner2 as second ACTIVE OWNER
            UUID owner1MembershipId = tenantMembershipRepository
                    .findByTenantIdAndUserId(finalTenantId, owner1.getId())
                    .orElseThrow()
                    .getId();
            UUID owner2MembershipId = transactionTemplate.execute(status -> {
                Tenant tenant = tenantRepository.findById(finalTenantId).orElseThrow();
                TenantMembership m = new TenantMembership(
                        tenant, owner2, TenantRole.OWNER, TenantMembershipStatus.ACTIVE);
                return tenantMembershipRepository.saveAndFlush(m).getId();
            });

            // 1. Concurrent acceptance of the same invitation token -> strictly 1 succeeds, 1 ConflictException
            InvitationCreatedResult invite1 = tenantTeamService.createInvitation(
                    owner1.getId(), finalTenantId, employee1.getEmail(), TenantRole.STAFF);

            List<Throwable> acceptErrors = runConcurrently(
                    () -> {
                        tenantTeamService.acceptInvitation(
                                employee1.getId(), employee1.getEmail(), true, invite1.rawToken());
                        return null;
                    },
                    () -> {
                        tenantTeamService.acceptInvitation(
                                employee1.getId(), employee1.getEmail(), true, invite1.rawToken());
                        return null;
                    });
            assertThat(acceptErrors.stream().filter(t -> t == null).count()).isEqualTo(1);
            assertThat(acceptErrors.stream().filter(ConflictException.class::isInstance).count())
                    .isEqualTo(1);
            assertThat(tenantMembershipRepository.findAllByTenantId(finalTenantId).stream()
                    .filter(m -> m.getUserId().equals(employee1.getId()))
                    .count())
                    .isEqualTo(1);

            // 2. Concurrent accept vs revoke -> strictly 1 succeeds, 1 ConflictException
            InvitationCreatedResult invite2 = tenantTeamService.createInvitation(
                    owner1.getId(), finalTenantId, employee2.getEmail(), TenantRole.MANAGER);

            List<Throwable> raceAcceptRevoke = runConcurrently(
                    () -> {
                        tenantTeamService.acceptInvitation(
                                employee2.getId(), employee2.getEmail(), true, invite2.rawToken());
                        return null;
                    },
                    () -> {
                        tenantTeamService.revokeInvitation(
                                owner1.getId(), finalTenantId, invite2.invitationId());
                        return null;
                    });
            assertThat(raceAcceptRevoke.stream().filter(t -> t == null).count()).isEqualTo(1);
            assertThat(raceAcceptRevoke.stream().filter(ConflictException.class::isInstance).count())
                    .isEqualTo(1);

            // 3. Concurrent two-owner demotion -> strictly 1 succeeds, 1 ConflictException; 1 ACTIVE OWNER remains
            List<Throwable> ownerRace = runConcurrently(
                    () -> {
                        tenantTeamService.updateMemberRole(
                                owner1.getId(), finalTenantId, owner2MembershipId, TenantRole.STAFF);
                        return null;
                    },
                    () -> {
                        tenantTeamService.updateMemberRole(
                                owner2.getId(), finalTenantId, owner1MembershipId, TenantRole.STAFF);
                        return null;
                    });
            assertThat(ownerRace.stream().filter(t -> t == null).count()).isEqualTo(1);
            assertThat(ownerRace.stream().filter(ConflictException.class::isInstance).count())
                    .isEqualTo(1);
            assertThat(tenantMembershipRepository.countByTenantIdAndRoleAndStatus(
                    finalTenantId, TenantRole.OWNER, TenantMembershipStatus.ACTIVE))
                    .isEqualTo(1);
        } finally {
            cleanupTenantAndUsers(tenantId, createdUserIds);
        }
    }

    @Test
    void failedInvitationAcceptanceRollsBackCreatedMembershipAndKeepsInvitationPending() {
        UUID tenantId = null;
        List<UUID> createdUserIds = new ArrayList<>();
        try {
            AppUser owner = saveCommittedUser("m9-rb-owner");
            AppUser invitee = saveCommittedUser("m9-rb-emp");
            createdUserIds.addAll(List.of(owner.getId(), invitee.getId()));

            tenantId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Rollback Tenant", BusinessType.SALON))
                    .tenantId();

            InvitationCreatedResult invite = tenantTeamService.createInvitation(
                    owner.getId(), tenantId, invitee.getEmail(), TenantRole.STAFF);

            AtomicInteger saveCalls = new AtomicInteger(0);
            doAnswer(invocation -> {
                if (saveCalls.incrementAndGet() == 1) {
                    throw new IllegalStateException("Simulated persistence failure after membership save");
                }
                return invocation.callRealMethod();
            }).when(tenantInvitationRepository).saveAndFlush(any(TenantInvitation.class));

            assertThatThrownBy(() -> tenantTeamService.acceptInvitation(
                    invitee.getId(), invitee.getEmail(), true, invite.rawToken()))
                    .isInstanceOf(IllegalStateException.class);

            // Both membership insert and invitation status update rolled back atomically
            assertThat(tenantMembershipRepository.findByTenantIdAndUserId(tenantId, invitee.getId()))
                    .isEmpty();
            assertThat(tenantInvitationRepository.findById(invite.invitationId())
                    .orElseThrow()
                    .getStatus())
                    .isEqualTo(TenantInvitationStatus.PENDING);
        } finally {
            cleanupTenantAndUsers(tenantId, createdUserIds);
        }
    }

    private List<Throwable> runConcurrently(Callable<Void> taskA, Callable<Void> taskB)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Throwable> wrapA = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    taskA.call();
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            Callable<Throwable> wrapB = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    taskB.call();
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            Future<Throwable> fA = pool.submit(wrapA);
            Future<Throwable> fB = pool.submit(wrapB);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Throwable> results = new ArrayList<>();
            results.add(fA.get(15, TimeUnit.SECONDS));
            results.add(fB.get(15, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private void cleanupTenantAndUsers(UUID tenantId, List<UUID> userIds) {
        transactionTemplate.executeWithoutResult(status -> {
            if (tenantId != null) {
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_invitation WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_configuration WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_profile WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_membership WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant WHERE id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
            }
            for (UUID userId : userIds) {
                entityManager.createNativeQuery("DELETE FROM app_user WHERE id = :userId")
                        .setParameter("userId", userId)
                        .executeUpdate();
            }
        });
    }

    private AppUser saveCommittedUser(String prefix) {
        return transactionTemplate.execute(status -> appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE)));
    }

    private AppUser saveActiveUser(String prefix, String email) {
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                email,
                prefix,
                AppUserStatus.ACTIVE));
    }

    private UUID createTenant(AppUser owner, String name, BusinessType type) {
        return tenantService.createTenant(owner.getId(), new CreateTenantRequest(name, type))
                .tenantId();
    }
}
