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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.GlobalExceptionHandler;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.config.SecurityConfig;
import java.time.Instant;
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

@WebMvcTest(controllers = {TenantTeamController.class, InvitationController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("webtest")
@TestPropertySource(properties = {
    "app.auth.frontend-origin=http://localhost:5173",
    "app.auth.frontend-url=http://localhost:5173/",
    "app.auth.cognito-domain=https://test.auth.ap-south-1.amazoncognito.com",
    "app.auth.logout-redirect-uri=http://localhost:5173/",
    "app.auth.cookie-secure=false"
})
class TenantTeamWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TenantTeamService tenantTeamService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void enforcesAuthenticationAndPublicInspectBoundaryAcrossTeamEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        UUID invitationId = UUID.randomUUID();

        // Tenant-scoped endpoints require auth
        mockMvc.perform(get("/api/tenants/{tenantId}/members", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role", tenantId, membershipId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/status", tenantId, membershipId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/invitations", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"staff@example.com\",\"role\":\"STAFF\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/tenants/{tenantId}/invitations/{invitationId}/revoke", tenantId, invitationId)
                        .with(csrf()))
                .andExpect(status().isUnauthorized());

        // Accept requires authenticated CognitoOidcUser principal
        mockMvc.perform(post("/api/invitations/accept")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"raw-token-value\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/invitations/accept")
                        .with(oidcLogin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"raw-token-value\"}"))
                .andExpect(status().isUnauthorized());

        // GET /api/invitations/inspect is not permitted anonymously
        mockMvc.perform(get("/api/invitations/inspect"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(tenantTeamService);
    }

    @Test
    void requiresCsrfForAllMutatingTeamAndInvitationEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        UUID invitationId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId, "owner@example.com", true);

        mockMvc.perform(post("/api/invitations/inspect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/invitations/accept")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"staff@example.com\",\"role\":\"STAFF\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/tenants/{tenantId}/invitations/{invitationId}/revoke", tenantId, invitationId)
                        .with(authentication(auth)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role", tenantId, membershipId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/status", tenantId, membershipId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tenantTeamService);
    }

    @Test
    void publicInspectAllowsUnauthenticatedPostWithCsrfAndReturnsMinimalPayload() throws Exception {
        Instant expiresAt = Instant.parse("2026-12-10T10:00:00Z");
        when(tenantTeamService.inspectInvitation("raw-token-123"))
                .thenReturn(new TenantTeamService.InvitationInspectionResult(
                        "Glow Studio",
                        "staff@example.com",
                        TenantRole.STAFF,
                        TenantInvitationStatus.PENDING,
                        expiresAt));

        mockMvc.perform(post("/api/invitations/inspect")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"raw-token-123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantName").value("Glow Studio"))
                .andExpect(jsonPath("$.email").value("staff@example.com"))
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.tenantId").doesNotExist())
                .andExpect(jsonPath("$.invitedByUserId").doesNotExist());
    }

    @Test
    void acceptExtractsIdentityStrictlyFromOidcPrincipalAndIgnoresSpoofedPayloadFields()
            throws Exception {
        UUID realUserId = UUID.randomUUID();
        UUID spoofedUserId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        UUID invitationId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-01T12:00:00Z");

        Authentication auth = localUserAuth(realUserId, "unverified@example.com", false);
        when(tenantTeamService.acceptInvitation(
                eq(realUserId), eq("unverified@example.com"), eq(false), eq("raw-token-123")))
                .thenThrow(new AccessDeniedException(
                        "Authenticated email must be verified before accepting an invitation"));

        // Attacker attempts to spoof emailVerified=true, email, and userId in JSON request body
        mockMvc.perform(post("/api/invitations/accept")
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "raw-token-123",
                                  "userId": "%s",
                                  "email": "spoofed@example.com",
                                  "emailVerified": true,
                                  "email_verified": true
                                }
                                """.formatted(spoofedUserId)))
                .andExpect(status().isForbidden());

        verify(tenantTeamService).acceptInvitation(
                realUserId, "unverified@example.com", false, "raw-token-123");

        Authentication verifiedAuth = localUserAuth(realUserId, "staff@example.com", true);
        when(tenantTeamService.acceptInvitation(
                realUserId, "staff@example.com", true, "raw-token-456"))
                .thenReturn(new TenantTeamService.InvitationAcceptanceResult(
                        new WorkspaceDto(tenantId, "Glow Studio", BusinessType.SALON, TenantRole.STAFF),
                        membershipId,
                        TenantMembershipStatus.ACTIVE,
                        invitationId,
                        now));

        mockMvc.perform(post("/api/invitations/accept")
                        .with(authentication(verifiedAuth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"raw-token-456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspace.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.workspace.role").value("STAFF"))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));
    }

    @Test
    void validatesDtosAndTranslatesServiceExceptionsConsistently() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId, "owner@example.com", true);

        // Invalid email format & blank token fail Bean Validation with 400
        mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-valid\",\"role\":\"STAFF\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/invitations/inspect")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"   \"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role", tenantId, membershipId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"INVALID_ROLE\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantTeamService);

        // Service 404, 409, 400, 403 mappings
        when(tenantTeamService.inspectInvitation("missing"))
                .thenThrow(new ResourceNotFoundException("Invitation not found"));
        mockMvc.perform(post("/api/invitations/inspect")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"missing\"}"))
                .andExpect(status().isNotFound());

        when(tenantTeamService.createInvitation(userId, tenantId, "dup@example.com", TenantRole.STAFF))
                .thenThrow(new ConflictException("Duplicate pending invitation"));
        mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@example.com\",\"role\":\"STAFF\"}"))
                .andExpect(status().isConflict());

        when(tenantTeamService.createInvitation(userId, tenantId, "badrole@example.com", TenantRole.OWNER))
                .thenThrow(new BadRequestException("Invitation role must be MANAGER or STAFF"));
        mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"badrole@example.com\",\"role\":\"OWNER\"}"))
                .andExpect(status().isBadRequest());

        when(tenantTeamService.listInvitations(eq(userId), eq(tenantId), any()))
                .thenReturn(List.of());
        mockMvc.perform(get("/api/tenants/{tenantId}/invitations", tenantId)
                        .with(authentication(auth)))
                .andExpect(status().isOk());
    }

    private static Authentication localUserAuth(
            UUID userId, String email, boolean emailVerified) {
        Instant now = Instant.now();
        OidcIdToken idToken = OidcIdToken.withTokenValue("test-id-token")
                .subject("sub-" + userId)
                .claim("email", email)
                .claim("email_verified", emailVerified)
                .claim("name", "Test User")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
        DefaultOidcUser delegate = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"), idToken, "sub");
        CognitoOidcUser principal = new CognitoOidcUser(userId, delegate);
        return new OAuth2AuthenticationToken(
                principal, principal.getAuthorities(), "cognito");
    }
}
