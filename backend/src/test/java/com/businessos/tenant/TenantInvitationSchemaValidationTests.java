package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validates M9 {@code tenant_invitation} PostgreSQL 16 schema, constraints, partial unique index,
 * historical invitation records, and tenant-scoped repository queries inside an auto-rolled-back
 * transaction so existing database rows remain untouched.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class TenantInvitationSchemaValidationTests {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantInvitationRepository invitationRepository;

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
    void persistsQueriesLocksAndIsolatesTenantInvitationsAndPreservesHistoricalStatuses() {
        AppUser inviter = appUserRepository.saveAndFlush(new AppUser(
                "cognito-sub-inviter-" + UUID.randomUUID(),
                "inviter@example.com",
                "Owner User",
                AppUserStatus.ACTIVE));
        AppUser acceptor = appUserRepository.saveAndFlush(new AppUser(
                "cognito-sub-acceptor-" + UUID.randomUUID(),
                "staff@example.com",
                "Staff User",
                AppUserStatus.ACTIVE));
        AppUser revoker = appUserRepository.saveAndFlush(new AppUser(
                "cognito-sub-revoker-" + UUID.randomUUID(),
                "admin@example.com",
                "Admin User",
                AppUserStatus.ACTIVE));

        Tenant tenantA = tenantRepository.saveAndFlush(
                new Tenant("Team Schema Tenant A", BusinessType.SALON, TenantStatus.ACTIVE));
        Tenant tenantB = tenantRepository.saveAndFlush(
                new Tenant("Team Schema Tenant B", BusinessType.TIFFIN, TenantStatus.ACTIVE));

        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        String hashPending = "1".repeat(64);
        String hashExpired = "2".repeat(64);
        String hashAccepted = "3".repeat(64);
        String hashRevoked = "4".repeat(64);
        String hashTenantB = "5".repeat(64);

        // Current valid pending invite + historical terminal/expired invites for the SAME email in tenantA
        TenantInvitation accepted = new TenantInvitation(
                tenantA.getId(),
                "Staff@Example.com",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                hashAccepted,
                now.plusSeconds(3600),
                inviter.getId());
        accepted.markAccepted(acceptor.getId(), now.minusSeconds(1200));
        accepted = invitationRepository.saveAndFlush(accepted);

        TenantInvitation revoked = new TenantInvitation(
                tenantA.getId(),
                "staff@example.com",
                TenantRole.MANAGER,
                TenantInvitationStatus.PENDING,
                hashRevoked,
                now.plusSeconds(3600),
                inviter.getId());
        revoked.markRevoked(revoker.getId(), now.minusSeconds(600));
        revoked = invitationRepository.saveAndFlush(revoked);

        TenantInvitation expired = new TenantInvitation(
                tenantA.getId(),
                "staff@example.com",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                hashExpired,
                now.minusSeconds(60),
                inviter.getId());
        expired.markExpired();
        expired = invitationRepository.saveAndFlush(expired);

        TenantInvitation activePending = invitationRepository.saveAndFlush(new TenantInvitation(
                tenantA.getId(),
                "  STAFF@example.com  ",
                TenantRole.MANAGER,
                TenantInvitationStatus.PENDING,
                hashPending,
                now.plusSeconds(7200),
                inviter.getId()));

        TenantInvitation overduePending = invitationRepository.saveAndFlush(new TenantInvitation(
                tenantA.getId(),
                "late@example.com",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                "6".repeat(64),
                now.minusSeconds(30),
                inviter.getId()));

        // Same email invited to Tenant B must succeed (tenant-scoped partial unique index)
        TenantInvitation tenantBPending = invitationRepository.saveAndFlush(new TenantInvitation(
                tenantB.getId(),
                "staff@example.com",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                hashTenantB,
                now.plusSeconds(7200),
                inviter.getId()));

        entityManager.flush();
        entityManager.clear();

        // Lookup by token hash + pessimistic write lock
        assertThat(invitationRepository.findByTokenHash(hashPending))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getId()).isEqualTo(activePending.getId());
                    assertThat(found.getEmail()).isEqualTo("staff@example.com");
                    assertThat(found.getRole()).isEqualTo(TenantRole.MANAGER);
                    assertThat(found.getCreatedAt()).isNotNull();
                    assertThat(found.getCreatedBy()).isNotNull();
                    assertThat(found.getUpdatedAt()).isNotNull();
                    assertThat(found.getUpdatedBy()).isNotNull();
                });

        assertThat(invitationRepository.findByTokenHashForUpdate(hashPending))
                .isPresent()
                .get()
                .extracting(TenantInvitation::getId)
                .isEqualTo(activePending.getId());

        // Tenant-scoped lookups enforce tenant isolation
        assertThat(invitationRepository.findByIdAndTenantId(activePending.getId(), tenantA.getId()))
                .isPresent();
        assertThat(invitationRepository.findByIdAndTenantId(activePending.getId(), tenantB.getId()))
                .isEmpty();
        assertThat(invitationRepository.findByIdAndTenantIdForUpdate(activePending.getId(), tenantB.getId()))
                .isEmpty();

        // List all vs status filter per tenant, preserving historical rows
        List<TenantInvitation> allTenantA =
                invitationRepository.findAllByTenantIdAndOptionalStatus(tenantA.getId(), null);
        assertThat(allTenantA).hasSize(5);

        assertThat(invitationRepository.findAllByTenantIdAndOptionalStatus(
                tenantA.getId(), TenantInvitationStatus.ACCEPTED))
                .extracting(TenantInvitation::getId)
                .containsExactly(accepted.getId());
        assertThat(invitationRepository.findAllByTenantIdAndOptionalStatus(
                tenantA.getId(), TenantInvitationStatus.REVOKED))
                .extracting(TenantInvitation::getId)
                .containsExactly(revoked.getId());
        assertThat(invitationRepository.findAllByTenantIdAndOptionalStatus(
                tenantA.getId(), TenantInvitationStatus.EXPIRED))
                .extracting(TenantInvitation::getId)
                .containsExactly(expired.getId());
        assertThat(invitationRepository.findAllByTenantIdAndOptionalStatus(
                tenantB.getId(), TenantInvitationStatus.PENDING))
                .extracting(TenantInvitation::getId)
                .containsExactly(tenantBPending.getId());

        // Pending lookup by tenant and normalized email
        assertThat(invitationRepository.findPendingByTenantIdAndEmail(
                tenantA.getId(), "staff@example.com"))
                .isPresent()
                .get()
                .extracting(TenantInvitation::getId)
                .isEqualTo(activePending.getId());

        // Expired pending query is tenant-scoped
        assertThat(invitationRepository.findExpiredPendingByTenantId(tenantA.getId(), now))
                .extracting(TenantInvitation::getId)
                .containsExactly(overduePending.getId());
        assertThat(invitationRepository.findExpiredPendingByTenantId(tenantB.getId(), now))
                .isEmpty();
    }

    @Test
    @Transactional
    void enforcesPostgresConstraintsAndDuplicatePendingPartialUniqueIndex() {
        AppUser inviter = appUserRepository.saveAndFlush(new AppUser(
                "cognito-sub-const-" + UUID.randomUUID(),
                "const-owner@example.com",
                "Owner",
                AppUserStatus.ACTIVE));
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Constraint Tenant", BusinessType.OTHER, TenantStatus.ACTIVE));

        Instant expiresAt = Instant.parse("2026-12-10T10:00:00Z");
        invitationRepository.saveAndFlush(new TenantInvitation(
                tenant.getId(),
                "duplicate@example.com",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                "a".repeat(64),
                expiresAt,
                inviter.getId()));
        entityManager.flush();

        // Duplicate PENDING invitation for same (tenant_id, email) violates partial unique index
        assertNativeInsertFails(
                tenant.getId(),
                "duplicate@example.com",
                "MANAGER",
                "PENDING",
                "b".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "uk_tenant_invitation_pending_email");

        // Duplicate token_hash violates unique constraint
        assertNativeInsertFails(
                tenant.getId(),
                "other@example.com",
                "STAFF",
                "PENDING",
                "a".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "uk_tenant_invitation_token_hash");

        // OWNER and ADMIN roles blocked at database level
        assertNativeInsertFails(
                tenant.getId(),
                "owner-invite@example.com",
                "OWNER",
                "PENDING",
                "c".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "chk_tenant_invitation_role");

        assertNativeInsertFails(
                tenant.getId(),
                "admin-invite@example.com",
                "ADMIN",
                "PENDING",
                "d".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "chk_tenant_invitation_role");

        // Unnormalized email rejected by check constraint
        assertNativeInsertFails(
                tenant.getId(),
                "  Upper@Example.com ",
                "STAFF",
                "PENDING",
                "e".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "chk_tenant_invitation_email_normalized");

        // ACCEPTED without accepted_at/accepted_by_user_id rejected
        assertNativeInsertFails(
                tenant.getId(),
                "bad-accept@example.com",
                "STAFF",
                "ACCEPTED",
                "f".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "chk_tenant_invitation_acceptance_metadata");

        // REVOKED without revoked_at/revoked_by_user_id rejected
        assertNativeInsertFails(
                tenant.getId(),
                "bad-revoke@example.com",
                "STAFF",
                "REVOKED",
                "7".repeat(64),
                expiresAt,
                inviter.getId(),
                null,
                null,
                null,
                null,
                "chk_tenant_invitation_revocation_metadata");

        // PENDING with acceptance metadata rejected
        assertNativeInsertFails(
                tenant.getId(),
                "pending-with-accept@example.com",
                "STAFF",
                "PENDING",
                "8".repeat(64),
                expiresAt,
                inviter.getId(),
                Instant.now(),
                inviter.getId(),
                null,
                null,
                "chk_tenant_invitation_acceptance_metadata");

        // Non-existent inviter FK rejected
        assertNativeInsertFails(
                tenant.getId(),
                "bad-fk@example.com",
                "STAFF",
                "PENDING",
                "9".repeat(64),
                expiresAt,
                UUID.randomUUID(),
                null,
                null,
                null,
                null,
                "fk_tenant_invitation_invited_by");
    }

    private void assertNativeInsertFails(
            UUID tenantId,
            String email,
            String role,
            String status,
            String tokenHash,
            Instant expiresAt,
            UUID invitedByUserId,
            Instant acceptedAt,
            UUID acceptedByUserId,
            Instant revokedAt,
            UUID revokedByUserId,
            String expectedConstraintName) {
        Session session = entityManager.unwrap(Session.class);
        assertThatThrownBy(() -> session.doWork(connection -> {
            Savepoint savepoint = connection.setSavepoint();
            String sql = """
                    INSERT INTO tenant_invitation (
                        id, tenant_id, email, role, status, token_hash, expires_at,
                        invited_by_user_id, accepted_at, accepted_by_user_id,
                        revoked_at, revoked_by_user_id,
                        created_at, created_by, updated_at, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                Timestamp nowTs = Timestamp.from(Instant.now());
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, tenantId);
                ps.setString(3, email);
                ps.setString(4, role);
                ps.setString(5, status);
                ps.setString(6, tokenHash);
                ps.setTimestamp(7, Timestamp.from(expiresAt));
                ps.setObject(8, invitedByUserId);
                ps.setTimestamp(9, acceptedAt != null ? Timestamp.from(acceptedAt) : null);
                ps.setObject(10, acceptedByUserId);
                ps.setTimestamp(11, revokedAt != null ? Timestamp.from(revokedAt) : null);
                ps.setObject(12, revokedByUserId);
                ps.setTimestamp(13, nowTs);
                ps.setObject(14, invitedByUserId);
                ps.setTimestamp(15, nowTs);
                ps.setObject(16, invitedByUserId);
                ps.executeUpdate();
            } catch (SQLException ex) {
                connection.rollback(savepoint);
                throw new IllegalStateException(ex.getMessage(), ex);
            }
            connection.rollback(savepoint);
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedConstraintName);
    }
}
