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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.security.access.AccessDeniedException;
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
    private TenantProfileRepository tenantProfileRepository;

    @MockitoSpyBean
    private TenantConfigurationRepository tenantConfigurationRepository;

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
        tenantProfileRepository.deleteAllInBatch();
        tenantConfigurationRepository.deleteAllInBatch();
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
    void employeesCannotCreateABusinessEvenWhenSuspended() throws Exception {
        AppUser employee = saveUser("sub-emp-" + UUID.randomUUID(), "emp@businessos.io", "Employee");
        Tenant employer = saveTenant("Employer Salon", BusinessType.SALON, TenantStatus.ACTIVE);
        tenantMembershipRepository.saveAndFlush(
                new TenantMembership(employer, employee, TenantRole.STAFF, TenantMembershipStatus.SUSPENDED));

        mockMvc.perform(get("/api/workspaces").with(authentication(localUserAuth(employee))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canCreateBusiness").value(false));

        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(employee)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Side Business","businessType":"SALON"}
                                """))
                .andExpect(status().isForbidden());

        assertThat(tenantRepository.findAll()).hasSize(1);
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

    @Test
    void createTenantInitializesNeutralConfigurationDefaultsAndRollsBackOnConfigurationFailure()
            throws Exception {
        AppUser owner = saveUser("sub-cfg-init-" + UUID.randomUUID(), "cfg-init@businessos.io", "Owner");

        String responseJson = mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Global Salon","businessType":"SALON"}
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID tenantId = UUID.fromString(
                com.jayway.jsonpath.JsonPath.read(responseJson, "$.tenantId"));

        TenantConfiguration config = tenantConfigurationRepository.findByTenantId(tenantId).orElseThrow();
        assertThat(config.getPreferredLanguage()).isEqualTo("en");
        assertThat(config.getTimezone()).isEqualTo("UTC");
        assertThat(config.getCreatedBy()).isEqualTo(owner.getId());
        assertThat(config.getUpdatedBy()).isEqualTo(owner.getId());
        assertThat(tenantProfileRepository.findByTenantId(tenantId)).isEmpty();

        // Configuration persistence failure must roll back Tenant and TenantMembership
        doThrow(new DataIntegrityViolationException("Simulated configuration failure"))
                .when(tenantConfigurationRepository)
                .save(any(TenantConfiguration.class));

        assertThatThrownBy(() -> tenantService.createTenant(
                owner.getId(),
                new CreateTenantRequest("Rollback Salon", BusinessType.SALON)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(tenantRepository.findAll()).hasSize(1);
        assertThat(tenantMembershipRepository.findAll()).hasSize(1);
    }

    @Test
    void profileAndConfigurationCrudEnforcesOptionalFieldsValidationAndAuditMetadata()
            throws Exception {
        AppUser owner = saveUser("sub-prof-crud-" + UUID.randomUUID(), "crud@businessos.io", "Owner");
        WorkspaceDto created = tenantService.createTenant(
                owner.getId(),
                new CreateTenantRequest("Studio Alpha", BusinessType.SALON));
        UUID tenantId = created.tenantId();

        // Initially profile GET succeeds with null optional fields without persisting duplicate rows
        mockMvc.perform(get("/api/tenants/{tenantId}/profile", tenantId)
                        .with(authentication(localUserAuth(owner))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist());

        // Initially configuration GET returns neutral defaults initialized during creation
        mockMvc.perform(get("/api/tenants/{tenantId}/configuration", tenantId)
                        .with(authentication(localUserAuth(owner))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.preferredLanguage").value("en"))
                .andExpect(jsonPath("$.timezone").value("UTC"));

        // PUT profile with partial optional fields (countryCode normalized to uppercase, nulls preserved)
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "  Neighborhood hair & beauty studio  ",
                                  "email": "hello@studioalpha.com",
                                  "website": "https://studioalpha.com",
                                  "city": "Austin",
                                  "countryCode": "us"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.description").value("Neighborhood hair & beauty studio"))
                .andExpect(jsonPath("$.email").value("hello@studioalpha.com"))
                .andExpect(jsonPath("$.website").value("https://studioalpha.com"))
                .andExpect(jsonPath("$.city").value("Austin"))
                .andExpect(jsonPath("$.countryCode").value("US"))
                .andExpect(jsonPath("$.phone").doesNotExist());

        // Second PUT updates existing single record rather than duplicating rows
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phone": "+1-512-555-0199"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+1-512-555-0199"))
                .andExpect(jsonPath("$.email").doesNotExist());
        assertThat(tenantProfileRepository.findAll()).hasSize(1);
        TenantProfile persistedProfile = tenantProfileRepository.findByTenantId(tenantId).orElseThrow();
        assertThat(persistedProfile.getCreatedBy()).isEqualTo(owner.getId());
        assertThat(persistedProfile.getUpdatedBy()).isEqualTo(owner.getId());

        // PUT configuration updates existing configuration row cleanly without duplicates
        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantId)
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "preferredLanguage": "en-US",
                                  "timezone": "America/Chicago"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredLanguage").value("en-US"))
                .andExpect(jsonPath("$.timezone").value("America/Chicago"));
        assertThat(tenantConfigurationRepository.findAll()).hasSize(1);

        // Unique constraints prevent duplicate tenant_profile / tenant_configuration per tenant in Postgres
        assertThatThrownBy(() -> tenantProfileRepository.saveAndFlush(new TenantProfile(tenantId)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tenantConfigurationRepository.saveAndFlush(
                new TenantConfiguration(tenantId, "en", "UTC")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void profileAndConfigurationEnforceAuthorizationAndCrossTenantIsolation() throws Exception {
        AppUser ownerA = saveUser("sub-iso-a-" + UUID.randomUUID(), "ownera@businessos.io", "Owner A");
        AppUser ownerB = saveUser("sub-iso-b-" + UUID.randomUUID(), "ownerb@businessos.io", "Owner B");
        AppUser suspendedUser = saveUser("sub-iso-susp-" + UUID.randomUUID(), "suspiso@businessos.io", "Suspended");
        AppUser inactiveUser = appUserRepository.saveAndFlush(new AppUser(
                "sub-iso-inact-" + UUID.randomUUID(),
                "inactiso@businessos.io",
                "Inactive",
                AppUserStatus.INACTIVE));

        WorkspaceDto tenantA = tenantService.createTenant(
                ownerA.getId(), new CreateTenantRequest("Tenant A", BusinessType.SALON));
        WorkspaceDto tenantB = tenantService.createTenant(
                ownerB.getId(), new CreateTenantRequest("Tenant B", BusinessType.TIFFIN));
        Tenant inactiveTenant = saveTenant("Closed Biz", BusinessType.OTHER, TenantStatus.INACTIVE);

        Tenant tenantAEntity = tenantRepository.findById(tenantA.tenantId()).orElseThrow();
        tenantMembershipRepository.saveAllAndFlush(List.of(
                new TenantMembership(tenantAEntity, suspendedUser, TenantRole.STAFF, TenantMembershipStatus.SUSPENDED),
                new TenantMembership(inactiveTenant, ownerA, TenantRole.OWNER, TenantMembershipStatus.ACTIVE)));

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/tenants/{tenantId}/profile", tenantA.tenantId()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/configuration", tenantA.tenantId()))
                .andExpect(status().isUnauthorized());

        // Inactive user -> 401
        mockMvc.perform(get("/api/tenants/{tenantId}/profile", tenantA.tenantId())
                        .with(authentication(localUserAuth(inactiveUser))))
                .andExpect(status().isUnauthorized());

        // Non-member (Owner B accessing Tenant A) -> 403
        mockMvc.perform(get("/api/tenants/{tenantId}/profile", tenantA.tenantId())
                        .with(authentication(localUserAuth(ownerB))))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantA.tenantId())
                        .with(authentication(localUserAuth(ownerB)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"fr\",\"timezone\":\"Europe/Paris\"}"))
                .andExpect(status().isForbidden());

        // Suspended membership -> 403
        mockMvc.perform(get("/api/tenants/{tenantId}/configuration", tenantA.tenantId())
                        .with(authentication(localUserAuth(suspendedUser))))
                .andExpect(status().isForbidden());

        // Inactive tenant (even for active OWNER) -> 404
        mockMvc.perform(get("/api/tenants/{tenantId}/profile", inactiveTenant.getId())
                        .with(authentication(localUserAuth(ownerA))))
                .andExpect(status().isNotFound());

        // Body tenantId spoofing cannot mutate Tenant B when calling Tenant A endpoint
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantA.tenantId())
                        .with(authentication(localUserAuth(ownerA)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "%s",
                                  "description": "Tenant A Only"
                                }
                                """.formatted(tenantB.tenantId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(tenantA.tenantId().toString()))
                .andExpect(jsonPath("$.description").value("Tenant A Only"));

        assertThat(tenantProfileRepository.findByTenantId(tenantB.tenantId())).isEmpty();
        assertThat(tenantConfigurationRepository.findByTenantId(tenantA.tenantId()))
                .get()
                .extracting(TenantConfiguration::getTimezone)
                .isEqualTo("UTC");
    }

    @Test
    void roleBasedWriteAuthorizationAllowsOwnerAndAdminAndRejectsManagerAndStaff() throws Exception {
        AppUser owner = saveUser("sub-rbac-owner-" + UUID.randomUUID(), "rbac-owner@businessos.io", "Owner");
        AppUser admin = saveUser("sub-rbac-admin-" + UUID.randomUUID(), "rbac-admin@businessos.io", "Admin");
        AppUser manager = saveUser("sub-rbac-mgr-" + UUID.randomUUID(), "rbac-mgr@businessos.io", "Manager");
        AppUser staff = saveUser("sub-rbac-staff-" + UUID.randomUUID(), "rbac-staff@businessos.io", "Staff");

        WorkspaceDto workspace = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("RBAC Salon", BusinessType.SALON));
        UUID tenantId = workspace.tenantId();
        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow();

        tenantMembershipRepository.saveAllAndFlush(List.of(
                new TenantMembership(tenant, admin, TenantRole.ADMIN, TenantMembershipStatus.ACTIVE),
                new TenantMembership(tenant, manager, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE),
                new TenantMembership(tenant, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE)));

        // All four active roles can GET profile and configuration (200 OK)
        for (AppUser member : List.of(owner, admin, manager, staff)) {
            mockMvc.perform(get("/api/tenants/{tenantId}/profile", tenantId)
                            .with(authentication(localUserAuth(member))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tenantId").value(tenantId.toString()));

            mockMvc.perform(get("/api/tenants/{tenantId}/configuration", tenantId)
                            .with(authentication(localUserAuth(member))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tenantId").value(tenantId.toString()));
        }

        // OWNER can PUT profile and configuration (200 OK)
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Updated by OWNER\",\"countryCode\":\"US\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Updated by OWNER"));

        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantId)
                        .with(authentication(localUserAuth(owner)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"en-US\",\"timezone\":\"America/New_York\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("America/New_York"));

        // ADMIN can PUT profile and configuration (200 OK)
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                        .with(authentication(localUserAuth(admin)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Updated by ADMIN\",\"countryCode\":\"CA\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Updated by ADMIN"))
                .andExpect(jsonPath("$.countryCode").value("CA"));

        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantId)
                        .with(authentication(localUserAuth(admin)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"fr-CA\",\"timezone\":\"America/Toronto\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredLanguage").value("fr-CA"))
                .andExpect(jsonPath("$.timezone").value("America/Toronto"));

        // MANAGER and STAFF are forbidden from PUT profile and configuration via HTTP (403 Forbidden)
        for (AppUser readOnlyMember : List.of(manager, staff)) {
            mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                            .with(authentication(localUserAuth(readOnlyMember)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"description\":\"Blocked update\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantId)
                            .with(authentication(localUserAuth(readOnlyMember)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"preferredLanguage\":\"de\",\"timezone\":\"Europe/Berlin\"}"))
                    .andExpect(status().isForbidden());
        }

        // Direct TenantService calls also enforce OWNER/ADMIN for writes
        UpdateTenantProfileRequest directProfileUpdate = new UpdateTenantProfileRequest(
                "Direct bypass attempt", null, null, null, null, null, null, null, null, null);
        UpdateTenantConfigurationRequest directConfigUpdate =
                new UpdateTenantConfigurationRequest("de", "Europe/Berlin");

        for (AppUser readOnlyMember : List.of(manager, staff)) {
            assertThatThrownBy(() ->
                            tenantService.updateTenantProfile(readOnlyMember.getId(), tenantId, directProfileUpdate))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() ->
                            tenantService.updateTenantConfiguration(
                                    readOnlyMember.getId(), tenantId, directConfigUpdate))
                    .isInstanceOf(AccessDeniedException.class);
        }

        // Verify persisted state was not altered by rejected MANAGER/STAFF attempts
        assertThat(tenantProfileRepository.findByTenantId(tenantId))
                .get()
                .extracting(TenantProfile::getDescription)
                .isEqualTo("Updated by ADMIN");
        assertThat(tenantConfigurationRepository.findByTenantId(tenantId))
                .get()
                .extracting(TenantConfiguration::getTimezone)
                .isEqualTo("America/Toronto");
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
