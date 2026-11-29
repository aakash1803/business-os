package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessos.common.BaseEntity;
import com.businessos.common.TenantBaseEntity;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Arrays;
import java.util.UUID;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.mapping.PersistentClass;
import org.hibernate.mapping.Property;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class IdentityAndTenantModelTests {

    @Test
    void appUserAndTenantExtendBaseEntityDirectlyWithoutTenantId() {
        assertThat(BaseEntity.class).isAssignableFrom(AppUser.class);
        assertThat(TenantBaseEntity.class.isAssignableFrom(AppUser.class)).isFalse();

        assertThat(BaseEntity.class).isAssignableFrom(Tenant.class);
        assertThat(TenantBaseEntity.class.isAssignableFrom(Tenant.class)).isFalse();
    }

    @Test
    void appUserMapsTableConstraintsAndColumns() throws NoSuchFieldException {
        Table table = AppUser.class.getAnnotation(Table.class);
        assertThat(table).isNotNull();
        assertThat(table.name()).isEqualTo("app_user");
        assertThat(Arrays.stream(table.uniqueConstraints())
                .map(UniqueConstraint::columnNames)
                .toList())
                .containsExactly(new String[] {"cognito_sub"});

        Column subCol = AppUser.class.getDeclaredField("cognitoSub").getAnnotation(Column.class);
        assertThat(subCol.name()).isEqualTo("cognito_sub");
        assertThat(subCol.nullable()).isFalse();
        assertThat(subCol.updatable()).isFalse();

        Column emailCol = AppUser.class.getDeclaredField("email").getAnnotation(Column.class);
        assertThat(emailCol.nullable()).isFalse();

        Enumerated statusEnum =
                AppUser.class.getDeclaredField("status").getAnnotation(Enumerated.class);
        assertThat(statusEnum.value()).isEqualTo(EnumType.STRING);
        assertThat(AppUserStatus.values())
                .containsExactlyInAnyOrder(AppUserStatus.ACTIVE, AppUserStatus.INACTIVE);
    }

    @Test
    void tenantMapsTableEnumsAndColumns() throws NoSuchFieldException {
        Table table = Tenant.class.getAnnotation(Table.class);
        assertThat(table).isNotNull();
        assertThat(table.name()).isEqualTo("tenant");

        Column nameCol = Tenant.class.getDeclaredField("name").getAnnotation(Column.class);
        assertThat(nameCol.nullable()).isFalse();

        assertThat(BusinessType.values())
                .containsExactlyInAnyOrder(BusinessType.SALON, BusinessType.TIFFIN, BusinessType.OTHER);
        assertThat(TenantStatus.values())
                .containsExactlyInAnyOrder(
                        TenantStatus.ACTIVE, TenantStatus.INACTIVE, TenantStatus.SUSPENDED);
    }

    @Test
    void tenantMembershipEnforcesUniquePairIndexesAndRoleMapping() throws NoSuchFieldException {
        Table table = TenantMembership.class.getAnnotation(Table.class);
        assertThat(table).isNotNull();
        assertThat(table.name()).isEqualTo("tenant_membership");

        assertThat(Arrays.stream(table.uniqueConstraints())
                .map(UniqueConstraint::columnNames)
                .toList())
                .containsExactly(new String[] {"tenant_id", "user_id"});

        assertThat(Arrays.stream(table.indexes()).map(Index::columnList).toList())
                .containsExactlyInAnyOrder("user_id", "tenant_id, status");

        ManyToOne tenantAssoc =
                TenantMembership.class.getDeclaredField("tenant").getAnnotation(ManyToOne.class);
        assertThat(tenantAssoc).isNotNull();
        assertThat(tenantAssoc.optional()).isFalse();
        JoinColumn tenantJoin =
                TenantMembership.class.getDeclaredField("tenant").getAnnotation(JoinColumn.class);
        assertThat(tenantJoin.name()).isEqualTo("tenant_id");
        assertThat(tenantJoin.nullable()).isFalse();
        assertThat(tenantJoin.foreignKey().name()).isEqualTo("fk_tenant_membership_tenant");

        ManyToOne userAssoc =
                TenantMembership.class.getDeclaredField("user").getAnnotation(ManyToOne.class);
        assertThat(userAssoc).isNotNull();
        assertThat(userAssoc.optional()).isFalse();
        JoinColumn userJoin =
                TenantMembership.class.getDeclaredField("user").getAnnotation(JoinColumn.class);
        assertThat(userJoin.name()).isEqualTo("user_id");
        assertThat(userJoin.nullable()).isFalse();
        assertThat(userJoin.foreignKey().name()).isEqualTo("fk_tenant_membership_user");

        assertThat(TenantRole.values())
                .containsExactlyInAnyOrder(
                        TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER, TenantRole.STAFF);
        assertThat(TenantMembershipStatus.values())
                .containsExactlyInAnyOrder(
                        TenantMembershipStatus.ACTIVE,
                        TenantMembershipStatus.INVITED,
                        TenantMembershipStatus.SUSPENDED);

        Tenant tenant = new Tenant("Glow Studio", BusinessType.SALON, TenantStatus.ACTIVE);
        UUID tenantId = UUID.randomUUID();
        ReflectionTestUtils.setField(tenant, "id", tenantId);

        AppUser user = new AppUser("cognito-sub-owner", "owner@glow.com", "Owner", AppUserStatus.ACTIVE);
        UUID userId = UUID.randomUUID();
        ReflectionTestUtils.setField(user, "id", userId);

        TenantMembership membership = new TenantMembership(
                tenant,
                user,
                TenantRole.OWNER,
                TenantMembershipStatus.ACTIVE);

        assertThat(membership.getTenantId()).isEqualTo(tenantId);
        assertThat(membership.getUserId()).isEqualTo(userId);
        assertThat(membership.getRole()).isEqualTo(TenantRole.OWNER);
        assertThat(membership.getStatus()).isEqualTo(TenantMembershipStatus.ACTIVE);
    }

    @Test
    void hibernateMetadataValidatesTenantMembershipColumnsAndReadOnlyMirrors() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            Metadata metadata = new MetadataSources(registry)
                    .addAnnotatedClass(BaseEntity.class)
                    .addAnnotatedClass(TenantBaseEntity.class)
                    .addAnnotatedClass(AppUser.class)
                    .addAnnotatedClass(Tenant.class)
                    .addAnnotatedClass(TenantMembership.class)
                    .addAnnotatedClass(TenantProfile.class)
                    .addAnnotatedClass(TenantConfiguration.class)
                    .buildMetadata();

            PersistentClass membershipMapping =
                    metadata.getEntityBinding(TenantMembership.class.getName());
            assertThat(membershipMapping).isNotNull();

            Property tenantAssoc = membershipMapping.getProperty("tenant");
            assertThat(tenantAssoc.isInsertable()).isTrue();
            assertThat(tenantAssoc.isUpdateable()).isFalse();

            Property tenantIdMirror = membershipMapping.getProperty("tenantId");
            assertThat(tenantIdMirror.isInsertable()).isFalse();
            assertThat(tenantIdMirror.isUpdateable()).isFalse();

            Property userAssoc = membershipMapping.getProperty("user");
            assertThat(userAssoc.isInsertable()).isTrue();
            assertThat(userAssoc.isUpdateable()).isFalse();

            Property userIdMirror = membershipMapping.getProperty("userId");
            assertThat(userIdMirror.isInsertable()).isFalse();
            assertThat(userIdMirror.isUpdateable()).isFalse();

            assertThat(membershipMapping.getTable().getUniqueKey("uk_tenant_membership_tenant_user"))
                    .isNotNull();

            PersistentClass profileMapping =
                    metadata.getEntityBinding(TenantProfile.class.getName());
            assertThat(profileMapping).isNotNull();
            assertThat(profileMapping.getTable().getUniqueKey("uk_tenant_profile_tenant_id"))
                    .isNotNull();

            PersistentClass configMapping =
                    metadata.getEntityBinding(TenantConfiguration.class.getName());
            assertThat(configMapping).isNotNull();
            assertThat(configMapping.getTable().getUniqueKey("uk_tenant_configuration_tenant_id"))
                    .isNotNull();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    @Test
    void tenantProfileAndConfigurationExtendTenantBaseEntityWithForeignKeysAndUniqueConstraints()
            throws NoSuchFieldException {
        assertThat(TenantBaseEntity.class).isAssignableFrom(TenantProfile.class);
        assertThat(TenantBaseEntity.class).isAssignableFrom(TenantConfiguration.class);

        Table profileTable = TenantProfile.class.getAnnotation(Table.class);
        assertThat(profileTable.name()).isEqualTo("tenant_profile");
        assertThat(Arrays.stream(profileTable.uniqueConstraints())
                .map(UniqueConstraint::columnNames)
                .toList())
                .containsExactly(new String[] {"tenant_id"});

        OneToOne profileTenantAssoc =
                TenantProfile.class.getDeclaredField("tenant").getAnnotation(OneToOne.class);
        assertThat(profileTenantAssoc).isNotNull();
        assertThat(profileTenantAssoc.optional()).isFalse();
        JoinColumn profileJoin =
                TenantProfile.class.getDeclaredField("tenant").getAnnotation(JoinColumn.class);
        assertThat(profileJoin.name()).isEqualTo("tenant_id");
        assertThat(profileJoin.insertable()).isFalse();
        assertThat(profileJoin.updatable()).isFalse();
        assertThat(profileJoin.foreignKey().name()).isEqualTo("fk_tenant_profile_tenant");

        Table configTable = TenantConfiguration.class.getAnnotation(Table.class);
        assertThat(configTable.name()).isEqualTo("tenant_configuration");
        assertThat(Arrays.stream(configTable.uniqueConstraints())
                .map(UniqueConstraint::columnNames)
                .toList())
                .containsExactly(new String[] {"tenant_id"});

        OneToOne configTenantAssoc =
                TenantConfiguration.class.getDeclaredField("tenant").getAnnotation(OneToOne.class);
        assertThat(configTenantAssoc).isNotNull();
        assertThat(configTenantAssoc.optional()).isFalse();
        JoinColumn configJoin =
                TenantConfiguration.class.getDeclaredField("tenant").getAnnotation(JoinColumn.class);
        assertThat(configJoin.name()).isEqualTo("tenant_id");
        assertThat(configJoin.insertable()).isFalse();
        assertThat(configJoin.updatable()).isFalse();
        assertThat(configJoin.foreignKey().name()).isEqualTo("fk_tenant_configuration_tenant");
    }
}
