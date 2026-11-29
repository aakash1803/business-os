package com.businessos.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.auth.CognitoOidcUser;
import com.businessos.auth.CognitoOidcUserService;
import com.businessos.auth.InactiveUserException;
import com.businessos.config.SecurityAuditorAware;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

class AppUserProvisioningAndCognitoTests {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void findsExistingUserByCognitoSubWithoutDuplicateCreation() {
        AppUserRepository repository = mock(AppUserRepository.class);
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        AppUser existing = new AppUser("cognito-sub-1", "existing@example.com", "Ada", AppUserStatus.ACTIVE);
        UUID localId = UUID.randomUUID();
        ReflectionTestUtils.setField(existing, "id", localId);

        when(repository.findByCognitoSub("cognito-sub-1")).thenReturn(Optional.of(existing));

        AppUserProvisioningService service = new AppUserProvisioningService(repository, txManager);
        AppUser resolved = service.findOrProvisionUser("cognito-sub-1", "changed@example.com", "Ada");

        assertThat(resolved.getId()).isEqualTo(localId);
        assertThat(resolved.getCognitoSub()).isEqualTo("cognito-sub-1");
        verify(repository).findByCognitoSub("cognito-sub-1");
        verify(repository, never()).saveAndFlush(any());
        assertThat(txManager.events).isEmpty();
    }

    @Test
    void provisionsNewUserInsideRequiresNewTransaction() {
        AppUserRepository repository = mock(AppUserRepository.class);
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        UUID generatedLocalId = UUID.randomUUID();

        when(repository.findByCognitoSub("non-uuid-cognito-sub")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isFalse();
            AppUser user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", generatedLocalId);
            return user;
        });

        AppUserProvisioningService service = new AppUserProvisioningService(repository, txManager);
        AppUser provisioned = service.findOrProvisionUser(
                "non-uuid-cognito-sub",
                "newuser@example.com",
                "Grace Hopper");

        assertThat(provisioned.getId()).isEqualTo(generatedLocalId);
        assertThat(provisioned.getCognitoSub()).isEqualTo("non-uuid-cognito-sub");
        assertThat(provisioned.getEmail()).isEqualTo("newuser@example.com");
        assertThat(provisioned.getName()).isEqualTo("Grace Hopper");
        assertThat(provisioned.getStatus()).isEqualTo(AppUserStatus.ACTIVE);
        assertThat(txManager.events).containsExactly("begin:tx-1(rw)", "commit:tx-1");
    }

    @Test
    void concurrentRaceRollsBackInnerTransactionBeforeRetryAndPreservesOuterTransaction() {
        AppUserRepository repository = mock(AppUserRepository.class);
        RecordingTransactionManager txManager = new RecordingTransactionManager();

        AppUser concurrentWinner =
                new AppUser("race-sub", "race@example.com", "Race User", AppUserStatus.ACTIVE);
        UUID winnerId = UUID.randomUUID();
        ReflectionTestUtils.setField(concurrentWinner, "id", winnerId);

        when(repository.findByCognitoSub("race-sub"))
                .thenReturn(Optional.empty())
                .thenAnswer(invocation -> {
                    // Retry lookup must run in a fresh read-only transaction after write tx rolled back
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                    assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
                    assertThat(txManager.events).contains("rollback:tx-2");
                    return Optional.of(concurrentWinner);
                });
        when(repository.saveAndFlush(any(AppUser.class)))
                .thenThrow(new DataIntegrityViolationException("uk_app_user_cognito_sub"));

        AppUserProvisioningService service = new AppUserProvisioningService(repository, txManager);
        TransactionTemplate outerTx = new TransactionTemplate(txManager);

        AppUser resolved = outerTx.execute(outerStatus -> {
            AppUser user = service.findOrProvisionUser("race-sub", "race@example.com", "Race User");
            assertThat(outerStatus.isRollbackOnly()).isFalse();
            return user;
        });

        assertThat(resolved).isNotNull();
        assertThat(resolved.getId()).isEqualTo(winnerId);
        assertThat(txManager.events).containsExactly(
                "begin:tx-1(rw)",
                "suspend:tx-1",
                "begin:tx-2(rw)",
                "rollback:tx-2",
                "resume:tx-1",
                "suspend:tx-1",
                "begin:tx-3(ro)",
                "commit:tx-3",
                "resume:tx-1",
                "commit:tx-1");
    }

    @Test
    void cognitoOidcUserServiceExposesLocalUuidAndWorksWithSecurityAuditorAware() {
        AppUserRepository repository = mock(AppUserRepository.class);
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        UUID localUserId = UUID.randomUUID();
        String cognitoSub = "ap-south-1-opaque-subject-id";

        when(repository.findByCognitoSub(cognitoSub)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", localUserId);
            return user;
        });

        OidcIdToken idToken = OidcIdToken.withTokenValue("mock-id-token")
                .subject(cognitoSub)
                .claim("email", "founder@businessos.io")
                .claim("name", "Founder")
                .build();
        OidcUser delegateUser = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"),
                idToken);

        @SuppressWarnings("unchecked")
        OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
        OidcUserRequest request = createOidcUserRequest(idToken);
        when(delegate.loadUser(request)).thenReturn(delegateUser);

        AppUserProvisioningService provisioningService =
                new AppUserProvisioningService(repository, txManager);
        CognitoOidcUserService oidcUserService =
                createCognitoOidcUserService(provisioningService, delegate);

        OidcUser loadedUser = oidcUserService.loadUser(request);

        assertThat(loadedUser).isInstanceOf(CognitoOidcUser.class);
        assertThat(loadedUser).isInstanceOf(AuthenticatedUserPrincipal.class);
        assertThat(((AuthenticatedUserPrincipal) loadedUser).getUserId()).isEqualTo(localUserId);
        assertThat(loadedUser.getSubject()).isEqualTo(cognitoSub);

        SecurityContextHolder.getContext().setAuthentication(
                new OAuth2AuthenticationToken(
                        loadedUser,
                        List.of(),
                        "cognito"));

        SecurityAuditorAware auditorAware = new SecurityAuditorAware();
        assertThat(auditorAware.getCurrentAuditor()).contains(localUserId);
    }

    @Test
    void rejectsOidcLoginWhenEmailClaimIsMissing() {
        AppUserRepository repository = mock(AppUserRepository.class);
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        OidcIdToken idToken = OidcIdToken.withTokenValue("mock-id-token")
                .subject("sub-without-email")
                .build();
        OidcUser delegateUser = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"),
                idToken);

        @SuppressWarnings("unchecked")
        OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
        OidcUserRequest request = createOidcUserRequest(idToken);
        when(delegate.loadUser(request)).thenReturn(delegateUser);

        CognitoOidcUserService oidcUserService = createCognitoOidcUserService(
                new AppUserProvisioningService(repository, txManager),
                delegate);

        assertThatThrownBy(() -> oidcUserService.loadUser(request))
                .isInstanceOf(OAuth2AuthenticationException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInactiveUserDuringOidcLoginWithoutReactivating() {
        UUID localUserId = UUID.randomUUID();
        String cognitoSub = "sub-inactive-user";
        AppUser inactiveUser = new AppUser(
                cognitoSub,
                "inactive@businessos.io",
                "Inactive Founder",
                AppUserStatus.INACTIVE);
        ReflectionTestUtils.setField(inactiveUser, "id", localUserId);

        AppUserRepository repository = mock(AppUserRepository.class);
        when(repository.findByCognitoSub(cognitoSub)).thenReturn(Optional.of(inactiveUser));
        RecordingTransactionManager txManager = new RecordingTransactionManager();

        OidcIdToken idToken = OidcIdToken.withTokenValue("mock-id-token")
                .subject(cognitoSub)
                .claim("email", "inactive@businessos.io")
                .claim("name", "Inactive Founder")
                .build();
        OidcUser delegateUser = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"),
                idToken);

        @SuppressWarnings("unchecked")
        OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
        OidcUserRequest request = createOidcUserRequest(idToken);
        when(delegate.loadUser(request)).thenReturn(delegateUser);

        CognitoOidcUserService oidcUserService = createCognitoOidcUserService(
                new AppUserProvisioningService(repository, txManager),
                delegate);

        assertThatThrownBy(() -> oidcUserService.loadUser(request))
                .isInstanceOf(InactiveUserException.class);
        assertThat(inactiveUser.getStatus()).isEqualTo(AppUserStatus.INACTIVE);
        verify(repository, never()).saveAndFlush(any());
    }

    private static CognitoOidcUserService createCognitoOidcUserService(
            AppUserProvisioningService provisioningService,
            OAuth2UserService<OidcUserRequest, OidcUser> delegate) {
        try {
            var constructor = CognitoOidcUserService.class.getDeclaredConstructor(
                    AppUserProvisioningService.class,
                    OAuth2UserService.class);
            constructor.setAccessible(true);
            return constructor.newInstance(provisioningService, delegate);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private static OidcUserRequest createOidcUserRequest(OidcIdToken idToken) {
        ClientRegistration registration = ClientRegistration.withRegistrationId("cognito")
                .clientId("test-client-id")
                .clientSecret("test-client-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost:8080/login/oauth2/code/cognito")
                .authorizationUri("https://test.auth.ap-south-1.amazoncognito.com/oauth2/authorize")
                .tokenUri("https://test.auth.ap-south-1.amazoncognito.com/oauth2/token")
                .userInfoUri("https://test.auth.ap-south-1.amazoncognito.com/oauth2/userInfo")
                .userNameAttributeName("sub")
                .scope("openid", "email", "profile")
                .build();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "mock-access-token",
                Instant.now(),
                Instant.now().plusSeconds(300));
        return new OidcUserRequest(registration, accessToken, idToken);
    }

    /**
     * In-memory Spring {@link AbstractPlatformTransactionManager} verifying real Spring
     * transaction propagation, suspension, rollback isolation, and commit ordering.
     */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        private final AtomicInteger counter = new AtomicInteger();
        private final List<String> events = new ArrayList<>();
        private TxHandle activeTx;

        @Override
        protected Object doGetTransaction() {
            return new TxHandle(activeTx);
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return ((TxHandle) transaction).id != null;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            String id = "tx-" + counter.incrementAndGet();
            TxHandle handle = (TxHandle) transaction;
            handle.id = id;
            activeTx = handle;
            events.add("begin:" + id + (definition.isReadOnly() ? "(ro)" : "(rw)"));
        }

        @Override
        protected Object doSuspend(Object transaction) {
            TxHandle suspended = new TxHandle(activeTx);
            activeTx = null;
            events.add("suspend:" + suspended.id);
            return suspended;
        }

        @Override
        protected void doResume(Object transaction, Object suspendedResources) {
            TxHandle resumed = (TxHandle) suspendedResources;
            activeTx = resumed;
            events.add("resume:" + resumed.id);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            TxHandle handle = (TxHandle) status.getTransaction();
            events.add("commit:" + handle.id);
            activeTx = null;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            TxHandle handle = (TxHandle) status.getTransaction();
            events.add("rollback:" + handle.id);
            activeTx = null;
        }

        private static final class TxHandle {
            private String id;

            private TxHandle(TxHandle existing) {
                this.id = existing != null ? existing.id : null;
            }
        }
    }
}
