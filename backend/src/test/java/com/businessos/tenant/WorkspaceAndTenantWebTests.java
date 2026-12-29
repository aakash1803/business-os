package com.businessos.tenant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.common.GlobalExceptionHandler;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.config.SecurityConfig;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {WorkspaceController.class, TenantController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("webtest")
@TestPropertySource(properties = {
    "app.auth.frontend-origin=http://localhost:5173",
    "app.auth.frontend-url=http://localhost:5173/",
    "app.auth.cognito-domain=https://test.auth.ap-south-1.amazoncognito.com",
    "app.auth.logout-redirect-uri=http://localhost:5173/",
    "app.auth.cookie-secure=false"
})
class WorkspaceAndTenantWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TenantService tenantService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void unauthenticatedRequestsReceive401() throws Exception {
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(get("/api/workspaces"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/tenants")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"My Salon\",\"businessType\":\"SALON\",\"ownerName\":\"Asha\",\"mobileNumber\":\"9876543210\",\"address\":\"1 MG Road\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/tenants/{tenantId}/context", tenantId))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(tenantService);
    }

    @Test
    void nonLocalOidcPrincipalWithoutAppUserUuidReceives401() throws Exception {
        mockMvc.perform(get("/api/workspaces").with(oidcLogin()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(tenantService);
    }

    @Test
    void listWorkspacesUsesAuthenticatedPrincipalUuid() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(tenantService.listWorkspaces(userId)).thenReturn(new WorkspaceListResponse(List.of(
                new WorkspaceDto(tenantId, "My Salon", BusinessType.SALON, TenantRole.OWNER)), false, List.of(), List.of()));

        mockMvc.perform(get("/api/workspaces").with(authentication(localUserAuth(userId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaces[0].tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.workspaces[0].name").value("My Salon"))
                .andExpect(jsonPath("$.workspaces[0].businessType").value("SALON"))
                .andExpect(jsonPath("$.workspaces[0].role").value("OWNER"));

        verify(tenantService).listWorkspaces(userId);
    }

    @Test
    void createTenantValidatesNameAndBusinessTypeAndRequiresCsrf() throws Exception {
        UUID userId = UUID.randomUUID();

        // Missing CSRF token -> 403
        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(userId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"My Salon\",\"businessType\":\"SALON\",\"ownerName\":\"Asha\",\"mobileNumber\":\"9876543210\",\"address\":\"1 MG Road\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\"}"))
                .andExpect(status().isForbidden());

        // Blank name -> 400
        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \",\"businessType\":\"SALON\",\"ownerName\":\"Asha\",\"mobileNumber\":\"9876543210\",\"address\":\"1 MG Road\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\"}"))
                .andExpect(status().isBadRequest());

        // Oversized name (> 255) -> 400
        String longName = "a".repeat(256);
        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + longName + "\",\"businessType\":\"SALON\",\"ownerName\":\"Asha\",\"mobileNumber\":\"9876543210\",\"address\":\"1 MG Road\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\"}"))
                .andExpect(status().isBadRequest());

        // Invalid businessType enum -> 400
        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"My Salon\",\"businessType\":\"INVALID_TYPE\",\"ownerName\":\"Asha\",\"mobileNumber\":\"9876543210\",\"address\":\"1 MG Road\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\"}"))
                .andExpect(status().isBadRequest());

        // Missing owner details -> 400
        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"My Salon\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantService);
    }

    @Test
    void createTenantReturns201AndIgnoresClientRoleOrUserIdFields() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID createdTenantId = UUID.randomUUID();

        when(tenantService.createTenant(eq(userId), any(CreateTenantRequest.class)))
                .thenReturn(new WorkspaceDto(
                        createdTenantId, "My Salon", BusinessType.SALON, TenantRole.OWNER));

        mockMvc.perform(post("/api/tenants")
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "My Salon",
                                  "businessType": "SALON",
                                  "ownerName":"Asha","mobileNumber":"9876543210","address":"1 MG Road","city":"Surat","state":"Gujarat","pincode":"395003",
                                  "role": "ADMIN",
                                  "userId": "%s",
                                  "status": "SUSPENDED"
                                }
                                """.formatted(otherUserId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tenantId").value(createdTenantId.toString()))
                .andExpect(jsonPath("$.name").value("My Salon"))
                .andExpect(jsonPath("$.businessType").value("SALON"))
                .andExpect(jsonPath("$.role").value("OWNER"));

        verify(tenantService).createTenant(
                userId,
                new CreateTenantRequest("My Salon", BusinessType.SALON, "Asha", "9876543210",
                        "1 MG Road", "Surat", "Gujarat", "395003", null, null, null));
    }

    @Test
    void tenantContextMapsNotFoundAndForbiddenResponses() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID missingTenantId = UUID.randomUUID();
        UUID forbiddenTenantId = UUID.randomUUID();

        when(tenantService.getTenantContext(userId, missingTenantId))
                .thenThrow(new ResourceNotFoundException("Tenant not found"));
        when(tenantService.getTenantContext(userId, forbiddenTenantId))
                .thenThrow(new AccessDeniedException("User does not have active membership in this tenant"));

        mockMvc.perform(get("/api/tenants/{tenantId}/context", missingTenantId)
                        .with(authentication(localUserAuth(userId))))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/tenants/{tenantId}/context", forbiddenTenantId)
                        .with(authentication(localUserAuth(userId))))
                .andExpect(status().isForbidden());
    }

    @Test
    void profileAndConfigurationRequireAuthenticationAndCsrf() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(get("/api/tenants/{tenantId}/profile", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/tenants/{tenantId}/configuration", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"en\",\"timezone\":\"UTC\"}"))
                .andExpect(status().isUnauthorized());

        // Missing CSRF token -> 403
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", tenantId)
                        .with(authentication(localUserAuth(userId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", tenantId)
                        .with(authentication(localUserAuth(userId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"en\",\"timezone\":\"UTC\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tenantService);
    }

    @Test
    void profileAndConfigurationValidateInputsAndIgnoreBodyTenantId() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID pathTenantId = UUID.randomUUID();
        UUID bodyTenantId = UUID.randomUUID();

        // Invalid email -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest());

        // Invalid website -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"website\":\"javascript:alert(1)\"}"))
                .andExpect(status().isBadRequest());

        // Invalid country code -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"countryCode\":\"ZZ\"}"))
                .andExpect(status().isBadRequest());

        // Invalid timezone -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"en\",\"timezone\":\"Mars/Olympus\"}"))
                .andExpect(status().isBadRequest());

        // Invalid language tag -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/configuration", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredLanguage\":\"123-bad\",\"timezone\":\"UTC\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantService);

        // Body tenantId is ignored; path tenantId is passed to service
        when(tenantService.updateTenantProfile(eq(userId), eq(pathTenantId), any(UpdateTenantProfileRequest.class)))
                .thenReturn(new TenantProfileDto(
                        pathTenantId, null, null, "hello@salon.test", "https://salon.test",
                        null, null, null, null, null, "US"));
        mockMvc.perform(put("/api/tenants/{tenantId}/profile", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "%s",
                                  "email": "hello@salon.test",
                                  "website": "https://salon.test",
                                  "countryCode": "US"
                                }
                                """.formatted(bodyTenantId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(pathTenantId.toString()))
                .andExpect(jsonPath("$.countryCode").value("US"));
    }

    private static Authentication localUserAuth(UUID userId) {
        DefaultOidcUser oidcUser = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"),
                OidcIdToken.withTokenValue("mock-id-token")
                        .subject("opaque-cognito-sub-" + userId)
                        .claim("email", "user@example.com")
                        .build());
        CognitoOidcUser principal = new CognitoOidcUser(userId, oidcUser);
        return new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "cognito");
    }
}
