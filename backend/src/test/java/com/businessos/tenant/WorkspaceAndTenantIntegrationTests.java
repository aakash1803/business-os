package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.auth.CognitoOidcUserService;
import com.businessos.auth.InactiveUserException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserProvisioningService;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class WorkspaceAndTenantIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @MockitoSpyBean
    private TenantMembershipRepository tenantMembershipRepository;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private AppUserProvisioningService appUserProvisioningService;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @AfterEach
    void cleanupDatabase() {
        tenantMembershipRepository.deleteAllInBatch();
        tenantRepository.deleteAllInBatch();
        appUserRepository.deleteAllInBatch();
    }

    @Test
    void listWorkspacesFiltersInactiveTenantsAndNonActiveMemberships() throws Exception {
        AppUser user = saveUser("sub-list-" + UUID.randomUUID(), "list@businessos.io", "List User");

        Tenant activeSalon = saveTenant("Glow Salon", BusinessType.SALON, TenantStatus.ACTIVE);
        Tenant activeTiffin = saveTenant("Spice Tiffin", BusinessType.TIFFIN, TenantStatus.ACTIVE);
        Tenant suspendedTarget = saveTenant("Suspended Place", BusinessType.OTHER, TenantStatus.ACTIVE);
        Tenant invitedTarget = saveTenant("Invited Place", BusinessType.OTHER, TenantStatus.ACTIVE);
        Tenant inactiveTenant = saveTenant("Closed Salon", BusinessType.SALON, TenantStatus.INACTIVE);

        tenantMembershipRepository.saveAll(List.of(
                new TenantMembership(activeSalon, user, TenantRole.OWNER, TenantMembershipStatus.ACTIVE),
                new TenantMembership(activeTiffin, user, TenantRole.STAFF, TenantMembershipStatus.ACTIVE),
                new TenantMembership(suspendedTarget, user, TenantRole.ADMIN, TenantMembershipStatus.SUSPENDED),
                new TenantMembership(invitedTarget, user, TenantRole.MANAGER, TenantMembershipStatus.INVITED),
                new TenantMembership(inactiveTenant, user, TenantRole.OWNER, TenantMembershipStatus.ACTIVE)));

        mockMvc.perform(get("/api/workspaces").with(authentication(localUserAuth(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaces", hasSize(2)))
                .andExpect(jsonPath("$.workspaces[*].name", containsInAnyOrder("Glow Salon", "Spice Tiffin")))
                .andExpect(jsonPath("$.workspaces[*].role", containsInAnyOrder("OWNER", "STAFF")))
                .andExpect(jsonPath("$.workspaces[0].idToken").doesNotExist())
                .andExpect(jsonPath("$.workspaces[0].accessToken").doesNotExist());
    }

    @Test
    void listWorkspacesReturnsEmptyListWhenUserHasNoMemberships() throws Exception {
        AppUser user = saveUser("sub-empty-" + UUID.randomUUID(), "empty@businessos.io", "Empty User");

        mockMvc.perform(get("/api/workspaces").with(authentication(localUserAuth(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaces", hasSize(0)));
    }

    @Test
    void createTenantPersistsTenantAndOwnerMembershipWithAuditFieldsAndIgnoresClientRole() throws Exception {
        AppUser owner = saveUser("sub-create-" + UUID.randomUUID(), "owner@businessos.io", "Owner");
        AppUser otherUser = saveUser("sub-other-" + UUID.randomUUID(), "other@businessos.io", "Other");

        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "  My Salon  ",
                                  "businessType": "SALON",
                                  "role": "ADMIN",
                                  "userId": "%s",
                                  "status": "SUSPENDED"
                                }
                                """.formatted(otherUser.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("My Salon"))
                .andExpect(jsonPath("$.businessType").value("SALON"))
                .andExpect(jsonPath("$.role").value("OWNER"));

        List<Tenant> tenants = tenantRepository.findAll();
        assertThat(tenants).hasSize(1);
        Tenant savedTenant = tenants.getFirst();
        assertThat(savedTenant.getName()).isEqualTo("My Salon");
        assertThat(savedTenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(savedTenant.getCreatedBy()).isEqualTo(owner.getId());
        assertThat(savedTenant.getUpdatedBy()).isEqualTo(owner.getId());
        assertThat(savedTenant.getCreatedAt()).isNotNull();

        List<TenantMembership> memberships = tenantMembershipRepository.findAllByUserId(owner.getId());
        assertThat(memberships).hasSize(1);
        TenantMembership savedMembership = memberships.getFirst();
        assertThat(savedMembership.getTenantId()).isEqualTo(savedTenant.getId());
        assertThat(savedMembership.getUserId()).isEqualTo(owner.getId());
        assertThat(savedMembership.getRole()).isEqualTo(TenantRole.OWNER);
        assertThat(savedMembership.getStatus()).isEqualTo(TenantMembershipStatus.ACTIVE);
        assertThat(savedMembership.getCreatedBy()).isEqualTo(owner.getId());
        assertThat(savedMembership.getUpdatedBy()).isEqualTo(owner.getId());

        assertThat(tenantMembershipRepository.findAllByUserId(otherUser.getId())).isEmpty();
    }

    @Test
    void membershipFailureRollsBackTenantCreationInPostgres() {
        AppUser user = saveUser("sub-rollback-" + UUID.randomUUID(), "rollback@businessos.io", "Rollback");

        doThrow(new DataIntegrityViolationException("Simulated membership failure"))
                .when(tenantMembershipRepository)
                .save(any(TenantMembership.class));

        assertThatThrownBy(() -> tenantService.createTenant(
                user.getId(),
                new CreateTenantRequest("Rollback Salon", BusinessType.SALON)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(tenantRepository.findAll()).isEmpty();
        assertThat(tenantMembershipRepository.findAll()).isEmpty();
    }

    @Test
    void tenantContextEnforcesActiveTenantAndActiveMembership() throws Exception {
        AppUser activeMember = saveUser("sub-ctx-active-" + UUID.randomUUID(), "active@businessos.io", "Active");
        AppUser nonMember = saveUser("sub-ctx-none-" + UUID.randomUUID(), "none@businessos.io", "None");
        AppUser suspendedMember = saveUser("sub-ctx-susp-" + UUID.randomUUID(), "susp@businessos.io", "Suspended");

        Tenant activeTenant = saveTenant("Active Studio", BusinessType.SALON, TenantStatus.ACTIVE);
        Tenant inactiveTenant = saveTenant("Inactive Studio", BusinessType.TIFFIN, TenantStatus.INACTIVE);

        tenantMembershipRepository.saveAll(List.of(
                new TenantMembership(activeTenant, activeMember, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE),
                new TenantMembership(activeTenant, suspendedMember, TenantRole.STAFF, TenantMembershipStatus.SUSPENDED),
                new TenantMembership(inactiveTenant, activeMember, TenantRole.OWNER, TenantMembershipStatus.ACTIVE)));

        // Active member in active tenant -> 200 OK
        mockMvc.perform(get("/api/tenants/{tenantId}/context", activeTenant.getId())
                        .with(authentication(localUserAuth(activeMember))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(activeTenant.getId().toString()))
                .andExpect(jsonPath("$.name").value("Active Studio"))
                .andExpect(jsonPath("$.businessType").value("SALON"))
                .andExpect(jsonPath("$.role").value("MANAGER"));

        // Non-member in active tenant -> 403 Forbidden
        mockMvc.perform(get("/api/tenants/{tenantId}/context", activeTenant.getId())
                        .with(authentication(localUserAuth(nonMember))))
                .andExpect(status().isForbidden());

        // Suspended member in active tenant -> 403 Forbidden
        mockMvc.perform(get("/api/tenants/{tenantId}/context", activeTenant.getId())
                        .with(authentication(localUserAuth(suspendedMember))))
                .andExpect(status().isForbidden());

        // Inactive tenant (even with active membership) -> 404 Not Found
        mockMvc.perform(get("/api/tenants/{tenantId}/context", inactiveTenant.getId())
                        .with(authentication(localUserAuth(activeMember))))
                .andExpect(status().isNotFound());

        // Nonexistent tenant -> 404 Not Found
        mockMvc.perform(get("/api/tenants/{tenantId}/context", UUID.randomUUID())
                        .with(authentication(localUserAuth(activeMember))))
                .andExpect(status().isNotFound());

        // Unauthenticated -> 401 Unauthorized
        mockMvc.perform(get("/api/tenants/{tenantId}/context", activeTenant.getId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void activeUserCanLoginAndAccessWorkspaceApis() throws Exception {
        AppUser activeUser = saveUser("sub-active-login-" + UUID.randomUUID(), "active-login@businessos.io", "Active");
        Tenant tenant = saveTenant("Sunrise Studio", BusinessType.SALON, TenantStatus.ACTIVE);
        tenantMembershipRepository.saveAndFlush(
                new TenantMembership(tenant, activeUser, TenantRole.OWNER, TenantMembershipStatus.ACTIVE));

        OidcUser loadedUser = loadViaCognitoOidcService(activeUser);
        Authentication auth = new OAuth2AuthenticationToken(loadedUser, loadedUser.getAuthorities(), "cognito");
        MockHttpSession session = authenticatedSession(auth);

        mockMvc.perform(get("/api/workspaces").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaces", hasSize(1)))
                .andExpect(jsonPath("$.workspaces[0].tenantId").value(tenant.getId().toString()));

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value(activeUser.getCognitoSub()));
    }

    @Test
    void inactiveUserCannotEstablishSessionOrAccessProtectedApis() throws Exception {
        AppUser inactiveUser = appUserRepository.saveAndFlush(
                new AppUser(
                        "sub-inactive-blocked-" + UUID.randomUUID(),
                        "inactive-blocked@businessos.io",
                        "Inactive User",
                        AppUserStatus.INACTIVE));
        Tenant activeTenant = saveTenant("Active Studio", BusinessType.SALON, TenantStatus.ACTIVE);
        tenantMembershipRepository.saveAndFlush(
                new TenantMembership(activeTenant, inactiveUser, TenantRole.OWNER, TenantMembershipStatus.ACTIVE));

        assertThatThrownBy(() -> loadViaCognitoOidcService(inactiveUser))
                .isInstanceOf(InactiveUserException.class);
        assertThat(appUserRepository.findById(inactiveUser.getId()))
                .get()
                .extracting(AppUser::getStatus)
                .isEqualTo(AppUserStatus.INACTIVE);

        // Even if an authenticated session existed before deactivation, protected endpoints reject it
        // and invalidate the session.
        MockHttpSession listSession = authenticatedSession(localUserAuth(inactiveUser));
        mockMvc.perform(get("/api/workspaces").session(listSession))
                .andExpect(status().isUnauthorized());
        assertThat(listSession.isInvalid()).isTrue();

        MockHttpSession createSession = authenticatedSession(localUserAuth(inactiveUser));
        mockMvc.perform(post("/api/tenants")
                        .session(createSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Blocked Salon","businessType":"SALON"}
                                """))
                .andExpect(status().isUnauthorized());
        assertThat(createSession.isInvalid()).isTrue();
        assertThat(tenantRepository.findAll()).hasSize(1);

        MockHttpSession contextSession = authenticatedSession(localUserAuth(inactiveUser));
        mockMvc.perform(get("/api/tenants/{tenantId}/context", activeTenant.getId()).session(contextSession))
                .andExpect(status().isUnauthorized());
        assertThat(contextSession.isInvalid()).isTrue();

        MockHttpSession meSession = authenticatedSession(localUserAuth(inactiveUser));
        mockMvc.perform(get("/api/auth/me").session(meSession))
                .andExpect(status().isUnauthorized());
        assertThat(meSession.isInvalid()).isTrue();
    }

    private OidcUser loadViaCognitoOidcService(AppUser user) {
        OidcIdToken idToken = OidcIdToken.withTokenValue("mock-id-token")
                .subject(user.getCognitoSub())
                .claim("email", user.getEmail())
                .claim("name", user.getName())
                .build();
        OidcUser delegateUser = new DefaultOidcUser(AuthorityUtils.createAuthorityList("ROLE_USER"), idToken);

        @SuppressWarnings("unchecked")
        OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
        ClientRegistration clientRegistration = ClientRegistration.withRegistrationId("cognito")
                .clientId("test-client-id")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://example.auth.us-east-1.amazoncognito.com/oauth2/authorize")
                .tokenUri("https://example.auth.us-east-1.amazoncognito.com/oauth2/token")
                .build();
        OidcUserRequest request = new OidcUserRequest(
                clientRegistration,
                new OAuth2AccessToken(
                        OAuth2AccessToken.TokenType.BEARER,
                        "mock-access-token",
                        Instant.now(),
                        Instant.now().plusSeconds(300)),
                idToken);
        when(delegate.loadUser(request)).thenReturn(delegateUser);

        CognitoOidcUserService service = new CognitoOidcUserService(appUserProvisioningService, delegate);
        return service.loadUser(request);
    }

    private static MockHttpSession authenticatedSession(Authentication authentication) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(authentication));
        return session;
    }

    private AppUser saveUser(String cognitoSub, String email, String name) {
        return appUserRepository.saveAndFlush(new AppUser(cognitoSub, email, name, AppUserStatus.ACTIVE));
    }

    private Tenant saveTenant(String name, BusinessType businessType, TenantStatus status) {
        return tenantRepository.saveAndFlush(new Tenant(name, businessType, status));
    }

    private static Authentication localUserAuth(AppUser user) {
        DefaultOidcUser oidcUser = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"),
                OidcIdToken.withTokenValue("mock-id-token")
                        .subject(user.getCognitoSub())
                        .claim("email", user.getEmail())
                        .build());
        CognitoOidcUser principal = new CognitoOidcUser(user.getId(), oidcUser);
        return new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "cognito");
    }
}
