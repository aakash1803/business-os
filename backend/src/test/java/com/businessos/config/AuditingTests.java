package com.businessos.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.common.BaseEntity;
import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.auditing.AuditingHandler;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import org.springframework.data.mapping.Association;
import org.springframework.data.mapping.context.AbstractMappingContext;
import org.springframework.data.mapping.model.AnnotationBasedPersistentProperty;
import org.springframework.data.mapping.model.BasicPersistentEntity;
import org.springframework.data.mapping.model.Property;
import org.springframework.data.mapping.model.SimpleTypeHolder;
import org.springframework.data.util.TypeInformation;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

class AuditingTests {

    private final SecurityAuditorAware auditorAware = new SecurityAuditorAware();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returnsSystemActorWhenSecurityContextIsEmpty() {
        SecurityContextHolder.clearContext();

        assertThat(auditorAware.getCurrentAuditor())
                .contains(SecurityAuditorAware.SYSTEM_ACTOR_ID);
    }

    @Test
    void returnsSystemActorForAnonymousAuthentication() {
        AnonymousAuthenticationToken anonymous = new AnonymousAuthenticationToken(
                "key",
                "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        SecurityContextHolder.getContext().setAuthentication(anonymous);

        assertThat(auditorAware.getCurrentAuditor())
                .contains(SecurityAuditorAware.SYSTEM_ACTOR_ID);
    }

    @Test
    void doesNotTreatCognitoSubjectAsUuidWhenLocalPrincipalIsMissing() {
        OidcUser oidcUser = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"),
                OidcIdToken.withTokenValue("mock-id-token")
                        .subject("non-uuid-cognito-sub")
                        .build());
        OAuth2AuthenticationToken auth = new OAuth2AuthenticationToken(
                oidcUser,
                oidcUser.getAuthorities(),
                "cognito");
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertThat(auditorAware.getCurrentAuditor())
                .contains(SecurityAuditorAware.SYSTEM_ACTOR_ID);
    }

    @Test
    void resolvesLocalUserUuidFromAuthenticatedOidcPrincipal() {
        UUID localUserId = UUID.randomUUID();
        UUID cognitoSubjectUuid = UUID.randomUUID();

        OidcUser principal = new TestLocalOidcUser(localUserId, cognitoSubjectUuid.toString());
        OAuth2AuthenticationToken auth = new OAuth2AuthenticationToken(
                principal,
                principal.getAuthorities(),
                "cognito");
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertThat(auditorAware.getCurrentAuditor())
                .contains(localUserId);
        assertThat(auditorAware.getCurrentAuditor().orElseThrow())
                .isNotEqualTo(cognitoSubjectUuid);
    }

    @Test
    void baseEntityAndTenantBaseEntityExposeExpectedJpaAnnotations() throws NoSuchFieldException {
        assertThat(BaseEntity.class.isAnnotationPresent(MappedSuperclass.class)).isTrue();
        EntityListeners listeners = BaseEntity.class.getAnnotation(EntityListeners.class);
        assertThat(listeners).isNotNull();
        assertThat(listeners.value()).containsExactly(AuditingEntityListener.class);

        assertThat(BaseEntity.class.getDeclaredField("id").isAnnotationPresent(Id.class)).isTrue();
        GeneratedValue generatedValue =
                BaseEntity.class.getDeclaredField("id").getAnnotation(GeneratedValue.class);
        assertThat(generatedValue).isNotNull();
        assertThat(generatedValue.strategy()).isEqualTo(GenerationType.UUID);

        assertThat(TenantBaseEntity.class.isAnnotationPresent(MappedSuperclass.class)).isTrue();
        Column tenantColumn =
                TenantBaseEntity.class.getDeclaredField("tenantId").getAnnotation(Column.class);
        assertThat(tenantColumn).isNotNull();
        assertThat(tenantColumn.name()).isEqualTo("tenant_id");
        assertThat(tenantColumn.nullable()).isFalse();
        assertThat(tenantColumn.updatable()).isFalse();
    }

    @Test
    void auditingHandlerPopulatesCreatedAndModifiedFieldsUsingSecurityAuditorAware() {
        TestMappingContext mappingContext = new TestMappingContext();
        mappingContext.setSimpleTypeHolder(new SimpleTypeHolder(Set.of(UUID.class), true));
        mappingContext.setInitialEntitySet(Set.of(SampleTenantEntity.class));
        mappingContext.initialize();

        AuditingHandler auditingHandler = AuditingHandler.from(mappingContext);
        auditingHandler.setAuditorAware(auditorAware);
        auditingHandler.afterPropertiesSet();

        UUID creatorId = UUID.randomUUID();
        OidcUser creator = new TestLocalOidcUser(creatorId, "cognito-creator-sub");
        SecurityContextHolder.getContext().setAuthentication(
                new OAuth2AuthenticationToken(creator, creator.getAuthorities(), "cognito"));

        SampleTenantEntity entity = new SampleTenantEntity();
        UUID tenantId = UUID.randomUUID();
        entity.setTenantId(tenantId);

        auditingHandler.markCreated(entity);

        assertThat(entity.getTenantId()).isEqualTo(tenantId);
        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getCreatedBy()).isEqualTo(creatorId);
        assertThat(entity.getUpdatedAt()).isNotNull();
        assertThat(entity.getUpdatedBy()).isEqualTo(creatorId);

        Instant originalCreatedAt = entity.getCreatedAt();

        // System operation updates the entity without an authenticated user
        SecurityContextHolder.clearContext();
        auditingHandler.markModified(entity);

        assertThat(entity.getCreatedAt()).isEqualTo(originalCreatedAt);
        assertThat(entity.getCreatedBy()).isEqualTo(creatorId);
        assertThat(entity.getUpdatedAt()).isAfterOrEqualTo(originalCreatedAt);
        assertThat(entity.getUpdatedBy()).isEqualTo(SecurityAuditorAware.SYSTEM_ACTOR_ID);
    }

    private static final class SampleTenantEntity extends TenantBaseEntity {}

    private static final class TestPersistentProperty
            extends AnnotationBasedPersistentProperty<TestPersistentProperty> {

        private TestPersistentProperty(
                Property property,
                BasicPersistentEntity<?, TestPersistentProperty> owner,
                SimpleTypeHolder simpleTypeHolder) {
            super(property, owner, simpleTypeHolder);
        }

        @Override
        protected Association<TestPersistentProperty> createAssociation() {
            return null;
        }
    }

    private static final class TestMappingContext
            extends AbstractMappingContext<
                    BasicPersistentEntity<Object, TestPersistentProperty>,
                    TestPersistentProperty> {

        @Override
        @SuppressWarnings("unchecked")
        protected <T> BasicPersistentEntity<Object, TestPersistentProperty> createPersistentEntity(
                TypeInformation<T> typeInformation) {
            return new BasicPersistentEntity<>((TypeInformation<Object>) typeInformation);
        }

        @Override
        protected TestPersistentProperty createPersistentProperty(
                Property property,
                BasicPersistentEntity<Object, TestPersistentProperty> owner,
                SimpleTypeHolder simpleTypeHolder) {
            return new TestPersistentProperty(property, owner, simpleTypeHolder);
        }
    }

    private static final class TestLocalOidcUser extends DefaultOidcUser
            implements AuthenticatedUserPrincipal {

        private final UUID userId;

        private TestLocalOidcUser(UUID userId, String cognitoSubject) {
            super(
                    List.of(),
                    OidcIdToken.withTokenValue("mock-id-token")
                            .subject(cognitoSubject)
                            .build());
            this.userId = userId;
        }

        @Override
        public UUID getUserId() {
            return userId;
        }
    }
}
