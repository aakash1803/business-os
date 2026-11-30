package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BaseEntity;
import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.PersistentClass;
import org.junit.jupiter.api.Test;

class TenantInvitationModelTests {

    @Test
    void tenantInvitationExtendsTenantBaseEntityAndBaseEntity() {
        assertThat(TenantBaseEntity.class).isAssignableFrom(TenantInvitation.class);
        assertThat(BaseEntity.class).isAssignableFrom(TenantInvitation.class);
    }

    @Test
    void mapsExpectedTableColumnsConstraintsAndIndexes() throws NoSuchFieldException {
        Table table = TenantInvitation.class.getAnnotation(Table.class);
        assertThat(table).isNotNull();
        assertThat(table.name()).isEqualTo("tenant_invitation");
        assertThat(Arrays.stream(table.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList())
                .containsExactly("uk_tenant_invitation_token_hash");
        assertThat(Arrays.stream(table.indexes()).map(Index::name).toList())
                .containsExactly("idx_tenant_invitation_tenant_status_expires");

        Column emailCol = TenantInvitation.class.getDeclaredField("email").getAnnotation(Column.class);
        assertThat(emailCol.nullable()).isFalse();
        assertThat(emailCol.length()).isEqualTo(320);

        Column tokenHashCol =
                TenantInvitation.class.getDeclaredField("tokenHash").getAnnotation(Column.class);
        assertThat(tokenHashCol.name()).isEqualTo("token_hash");
        assertThat(tokenHashCol.nullable()).isFalse();
        assertThat(tokenHashCol.length()).isEqualTo(64);

        Column invitedByCol = TenantInvitation.class
                .getDeclaredField("invitedByUserId")
                .getAnnotation(Column.class);
        assertThat(invitedByCol.name()).isEqualTo("invited_by_user_id");
        assertThat(invitedByCol.nullable()).isFalse();
        assertThat(invitedByCol.updatable()).isFalse();

        Enumerated roleEnum =
                TenantInvitation.class.getDeclaredField("role").getAnnotation(Enumerated.class);
        assertThat(roleEnum.value()).isEqualTo(EnumType.STRING);

        Enumerated statusEnum =
                TenantInvitation.class.getDeclaredField("status").getAnnotation(Enumerated.class);
        assertThat(statusEnum.value()).isEqualTo(EnumType.STRING);

        assertThat(TenantInvitationStatus.values())
                .containsExactlyInAnyOrder(
                        TenantInvitationStatus.PENDING,
                        TenantInvitationStatus.ACCEPTED,
                        TenantInvitationStatus.REVOKED,
                        TenantInvitationStatus.EXPIRED);
    }

    @Test
    void normalizesEmailsEnforcesInvitableRolesAndMaintainsTransitionMetadata() {
        UUID tenantId = UUID.randomUUID();
        UUID inviterId = UUID.randomUUID();
        UUID acceptorId = UUID.randomUUID();
        UUID revokerId = UUID.randomUUID();
        Instant expiresAt = Instant.parse("2026-12-10T10:00:00Z");

        TenantInvitation invitation = new TenantInvitation(
                tenantId,
                "  Staff.Member@Example.COM ",
                TenantRole.STAFF,
                TenantInvitationStatus.PENDING,
                "a".repeat(64),
                expiresAt,
                inviterId);
        assertThat(invitation.getEmail()).isEqualTo("staff.member@example.com");
        assertThat(invitation.getRole()).isEqualTo(TenantRole.STAFF);
        assertThat(invitation.getTenantId()).isEqualTo(tenantId);

        assertThatThrownBy(() -> new TenantInvitation(
                tenantId,
                "owner@example.com",
                TenantRole.OWNER,
                TenantInvitationStatus.PENDING,
                "b".repeat(64),
                expiresAt,
                inviterId))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new TenantInvitation(
                tenantId,
                "admin@example.com",
                TenantRole.ADMIN,
                TenantInvitationStatus.PENDING,
                "c".repeat(64),
                expiresAt,
                inviterId))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> invitation.setEmail("   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> invitation.setTokenHash("   "))
                .isInstanceOf(IllegalArgumentException.class);

        Instant acceptedAt = Instant.parse("2026-12-01T12:00:00Z");
        invitation.markAccepted(acceptorId, acceptedAt);
        assertThat(invitation.getStatus()).isEqualTo(TenantInvitationStatus.ACCEPTED);
        assertThat(invitation.getAcceptedByUserId()).isEqualTo(acceptorId);
        assertThat(invitation.getAcceptedAt()).isEqualTo(acceptedAt);
        assertThat(invitation.getRevokedAt()).isNull();
        assertThat(invitation.getRevokedByUserId()).isNull();

        Instant revokedAt = Instant.parse("2026-12-02T12:00:00Z");
        invitation.markRevoked(revokerId, revokedAt);
        assertThat(invitation.getStatus()).isEqualTo(TenantInvitationStatus.REVOKED);
        assertThat(invitation.getRevokedByUserId()).isEqualTo(revokerId);
        assertThat(invitation.getRevokedAt()).isEqualTo(revokedAt);
        assertThat(invitation.getAcceptedAt()).isNull();
        assertThat(invitation.getAcceptedByUserId()).isNull();

        invitation.markExpired();
        assertThat(invitation.getStatus()).isEqualTo(TenantInvitationStatus.EXPIRED);
        assertThat(invitation.getAcceptedAt()).isNull();
        assertThat(invitation.getRevokedAt()).isNull();
    }

    @Test
    void hibernateMetadataBuildsCleanlyWithTenantBaseEntity() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BaseEntity.class)
                    .addAnnotatedClass(TenantBaseEntity.class)
                    .addAnnotatedClass(TenantInvitation.class)
                    .buildMetadata();

            PersistentClass binding = metadata.getEntityBinding(TenantInvitation.class.getName());
            assertThat(binding).isNotNull();
            assertThat(binding.getTable().getUniqueKey("uk_tenant_invitation_token_hash"))
                    .isNotNull();
            assertThat(binding.getProperty("invitedByUserId").isUpdateable()).isFalse();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
