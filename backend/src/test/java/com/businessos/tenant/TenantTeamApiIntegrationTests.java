package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Full-stack MockMvc API integration tests for M9 team & invitation REST endpoints backed by
 * PostgreSQL 16. Each test creates isolated rows and deletes only its own rows in {@code finally}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class TenantTeamApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMembershipRepository tenantMembershipRepository;

    @Autowired
    private TenantInvitationRepository tenantInvitationRepository;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private EntityManager entityManager;

    @Test
    void fullInvitationInspectionAcceptanceRevocationAndRolePermissionsEndToEnd() throws Exception {
        UUID tenantAId = null;
        UUID tenantBId = null;
        List<UUID> userIds = new ArrayList<>();
        try {
            AppUser owner = saveCommittedUser("api-m9-owner", "api-owner@businessos.io");
            AppUser admin = saveCommittedUser("api-m9-admin", "api-admin@businessos.io");
            AppUser manager = saveCommittedUser("api-m9-mgr", "api-mgr@businessos.io");
            AppUser staff = saveCommittedUser("api-m9-staff", "api-staff@businessos.io");
            AppUser invitee = saveCommittedUser("api-m9-invitee", "New.Staff@Example.COM");
            AppUser outsider = saveCommittedUser("api-m9-out", "outsider@businessos.io");
            userIds.addAll(List.of(
                    owner.getId(), admin.getId(), manager.getId(), staff.getId(),
                    invitee.getId(), outsider.getId()));

            tenantAId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Alpha Salon", BusinessType.SALON))
                    .tenantId();
            tenantBId = tenantService.createTenant(
                    outsider.getId(), new CreateTenantRequest("Beta Tiffin", BusinessType.TIFFIN))
                    .tenantId();
            UUID finalTenantAId = tenantAId;

            transactionTemplate.executeWithoutResult(status -> {
                Tenant tenantA = tenantRepository.findById(finalTenantAId).orElseThrow();
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantA, admin, TenantRole.OWNER, TenantMembershipStatus.ACTIVE));
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantA, manager, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantA, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));
            });

            // 1. All active roles can list members; cognitoSub omitted
            for (AppUser member : List.of(owner, admin, manager, staff)) {
                mockMvc.perform(get("/api/tenants/{tenantId}/members", tenantAId)
                                .with(authentication(localAuth(member, true))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", hasSize(4)))
                        .andExpect(jsonPath("$[0].cognitoSub").doesNotExist());
            }
            mockMvc.perform(get("/api/tenants/{tenantId}/members", tenantAId)
                            .param("status", "SUSPENDED")
                            .with(authentication(localAuth(staff, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));

            // 2. Only OWNER/ADMIN can list/create/revoke invitations
            for (AppUser denied : List.of(manager, staff, outsider)) {
                mockMvc.perform(get("/api/tenants/{tenantId}/invitations", tenantAId)
                                .with(authentication(localAuth(denied, true))))
                        .andExpect(status().isForbidden());
                mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantAId)
                                .with(authentication(localAuth(denied, true)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"x@example.com\"}"))
                        .andExpect(status().isForbidden());
            }

            // 3. Invalid invitation roles rejected
            mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantAId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"x@example.com\",\"roleIds\":[\"00000000-0000-0000-0000-000000000001\"]}"))
                    .andExpect(status().isBadRequest());

            // 4. ADMIN creates invitation -> returns raw token once, no tokenHash
            MvcResult createResult = mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantAId)
                            .with(authentication(localAuth(admin, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"  New.Staff@Example.COM  \"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.email").value("new.staff@example.com"))
                    .andExpect(jsonPath("$.role").value("STAFF"))
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.invitationToken").isNotEmpty())
                    .andExpect(jsonPath("$.tokenHash").doesNotExist())
                    .andReturn();

            JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
            UUID invitationId = UUID.fromString(createdJson.get("invitationId").asText());
            String rawToken = createdJson.get("invitationToken").asText();

            // Listing invitations never exposes tokenHash or invitationToken
            mockMvc.perform(get("/api/tenants/{tenantId}/invitations", tenantAId)
                            .with(authentication(localAuth(owner, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].tokenHash").doesNotExist())
                    .andExpect(jsonPath("$[0].invitationToken").doesNotExist());

            // 5. Public POST /api/invitations/inspect works unauthenticated with CSRF
            mockMvc.perform(post("/api/invitations/inspect")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawToken + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tenantName").value("Alpha Salon"))
                    .andExpect(jsonPath("$.email").value("new.staff@example.com"))
                    .andExpect(jsonPath("$.role").value("STAFF"))
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.tokenHash").doesNotExist());

            // Invalid token inspect returns 404
            mockMvc.perform(post("/api/invitations/inspect")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"non-existent-token\"}"))
                    .andExpect(status().isNotFound());

            // 6. Unauthenticated accept -> 401; spoofed email / unverified email -> 403
            mockMvc.perform(post("/api/invitations/accept")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawToken + "\"}"))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post("/api/invitations/accept")
                            .with(authentication(localAuth(outsider, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "token": "%s",
                                      "email": "new.staff@example.com",
                                      "emailVerified": true
                                    }
                                    """.formatted(rawToken)))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/invitations/accept")
                            .with(authentication(localAuth(invitee, false)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "token": "%s",
                                      "emailVerified": true
                                    }
                                    """.formatted(rawToken)))
                    .andExpect(status().isForbidden());

            // 7. Authentic verified OIDC user accepts invitation -> creates ACTIVE membership with invited role
            mockMvc.perform(post("/api/invitations/accept")
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawToken + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.workspace.tenantId").value(tenantAId.toString()))
                    .andExpect(jsonPath("$.workspace.role").value("STAFF"))
                    .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"))
                    .andExpect(jsonPath("$.invitationId").value(invitationId.toString()));

            // Re-accept -> 409 Conflict
            mockMvc.perform(post("/api/invitations/accept")
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawToken + "\"}"))
                    .andExpect(status().isConflict());

            // 8. Second invitation -> test expiration inspection + revocation + cross-tenant isolation
            MvcResult secondCreate = mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantAId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"to-revoke@example.com\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            JsonNode secondJson = objectMapper.readTree(secondCreate.getResponse().getContentAsString());
            UUID secondInviteId = UUID.fromString(secondJson.get("invitationId").asText());
            String secondRawToken = secondJson.get("invitationToken").asText();

            // Cross-tenant revoke against tenantB returns 404 (not found in tenantB)
            mockMvc.perform(post("/api/tenants/{tenantId}/invitations/{invitationId}/revoke",
                                    tenantBId, secondInviteId)
                            .with(authentication(localAuth(outsider, true)))
                            .with(csrf()))
                    .andExpect(status().isNotFound());

            // OWNER revokes invitation -> 200 REVOKED
            mockMvc.perform(post("/api/tenants/{tenantId}/invitations/{invitationId}/revoke",
                                    tenantAId, secondInviteId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REVOKED"))
                    .andExpect(jsonPath("$.revokedByUserId").value(owner.getId().toString()));

            // Inspecting expired invitation reports status EXPIRED cleanly
            MvcResult thirdCreate = mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantAId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"expired@example.com\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            JsonNode thirdJson = objectMapper.readTree(thirdCreate.getResponse().getContentAsString());
            UUID expiredId = UUID.fromString(thirdJson.get("invitationId").asText());
            String expiredRawToken = thirdJson.get("invitationToken").asText();

            transactionTemplate.executeWithoutResult(status -> {
                TenantInvitation inv = tenantInvitationRepository.findById(expiredId).orElseThrow();
                inv.setExpiresAt(Instant.now().minusSeconds(60));
                tenantInvitationRepository.saveAndFlush(inv);
            });

            mockMvc.perform(post("/api/invitations/inspect")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + expiredRawToken + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("EXPIRED"));

            // 9. Membership role & status endpoints + last-owner & ADMIN checks
            UUID staffMembershipId = tenantMembershipRepository
                    .findByTenantIdAndUserId(finalTenantAId, staff.getId())
                    .orElseThrow()
                    .getId();
            UUID ownerMembershipId = tenantMembershipRepository
                    .findByTenantIdAndUserId(finalTenantAId, owner.getId())
                    .orElseThrow()
                    .getId();

            // STAFF cannot update roles or statuses
            mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role",
                                    tenantAId, staffMembershipId)
                            .with(authentication(localAuth(staff, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"OWNER\"}"))
                    .andExpect(status().isForbidden());

            UUID adminMembershipId = tenantMembershipRepository
                    .findByTenantIdAndUserId(finalTenantAId, admin.getId())
                    .orElseThrow()
                    .getId();
            mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role",
                                    tenantAId, adminMembershipId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"STAFF\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("STAFF"));

            // Last OWNER cannot self-demote or self-suspend -> 409 Conflict
            mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role",
                                    tenantAId, ownerMembershipId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"STAFF\"}"))
                    .andExpect(status().isConflict());
            mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/status",
                                    tenantAId, ownerMembershipId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"SUSPENDED\"}"))
                    .andExpect(status().isConflict());

            // OWNER promotes STAFF->ADMIN and suspends/reactivates them
            mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/role",
                                    tenantAId, staffMembershipId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"OWNER\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("OWNER"));

            mockMvc.perform(patch("/api/tenants/{tenantId}/members/{membershipId}/status",
                                    tenantAId, staffMembershipId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"SUSPENDED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SUSPENDED"));

            assertThat(secondRawToken).isNotBlank();
        } finally {
            cleanupTenantsAndUsers(
                    listOfNullable(tenantAId, tenantBId), userIds);
        }
    }

    @Test
    void invitedEmployeeCanOnboardByVerifiedEmailWithoutTheLink() throws Exception {
        UUID tenantId = null;
        List<UUID> userIds = new ArrayList<>();
        try {
            AppUser owner = saveCommittedUser("api-onb-owner", "onb-owner@businessos.io");
            AppUser invitee = saveCommittedUser("api-onb-emp", "onb-emp@businessos.io");
            AppUser other = saveCommittedUser("api-onb-other", "onb-other@businessos.io");
            userIds.addAll(List.of(owner.getId(), invitee.getId(), other.getId()));
            tenantId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Onboard Salon", BusinessType.SALON))
                    .tenantId();

            MvcResult created = mockMvc.perform(post("/api/tenants/{tenantId}/invitations", tenantId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"onb-emp@businessos.io\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            String invitationId = objectMapper.readTree(created.getResponse().getContentAsString())
                    .get("invitationId").asText();

            mockMvc.perform(get("/api/invitations/pending")
                            .with(authentication(localAuth(invitee, false))))
                    .andExpect(jsonPath("$", hasSize(0)));
            mockMvc.perform(get("/api/invitations/pending")
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].tenantName").value("Onboard Salon"));

            mockMvc.perform(post("/api/invitations/{id}/accept", invitationId)
                            .with(authentication(localAuth(other, true)))
                            .with(csrf()))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/api/invitations/{id}/accept", invitationId)
                            .with(authentication(localAuth(invitee, false)))
                            .with(csrf()))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/invitations/{id}/accept", invitationId)
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.workspace.role").value("STAFF"));

            // Nothing in the business opens until the employee has given their details
            mockMvc.perform(get("/api/workspaces").with(authentication(localAuth(invitee, true))))
                    .andExpect(jsonPath("$.pendingOnboardingTenantIds[0]").value(tenantId.toString()));
            mockMvc.perform(get("/api/tenants/{id}/context", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/tenants/{id}/onboarding", tenantId)
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Ravi\"}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/tenants/{id}/onboarding", tenantId)
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Ravi\",\"lastName\":\"Shah\",\"address\":\"1 MG Road\","
                                    + "\"block\":\"A\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\",\"phone\":\"9876543210\"}"))
                    .andExpect(status().isNoContent());
            // Details alone do not open the business: the Aadhaar copy is needed too
            mockMvc.perform(get("/api/tenants/{id}/context", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(multipart("/api/tenants/{id}/onboarding/aadhaar", tenantId)
                            .file(new org.springframework.mock.web.MockMultipartFile(
                                    "file", "masked.pdf", "application/pdf", "%PDF-1.4".getBytes()))
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf()))
                    .andExpect(status().isNoContent());
            mockMvc.perform(get("/api/tenants/{id}/context", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isOk());

            // Employees can read their own profile but cannot submit their details again
            mockMvc.perform(get("/api/tenants/{id}/me", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Ravi Shah"))
                    .andExpect(jsonPath("$.phone").value("9876543210"));
            mockMvc.perform(post("/api/tenants/{id}/onboarding", tenantId)
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"X\",\"lastName\":\"Y\",\"address\":\"Z\","
                                    + "\"block\":\"A\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\",\"phone\":\"9000000000\"}"))
                    .andExpect(status().isConflict());

            // Attendance: the employee can check in and out repeatedly, and the owner sees each session
            String attendance = "/api/tenants/{id}/attendance";
            mockMvc.perform(post(attendance + "/check-out", tenantId)
                            .with(authentication(localAuth(invitee, true))).with(csrf()))
                    .andExpect(status().isConflict());
            mockMvc.perform(post(attendance + "/check-in", tenantId)
                            .with(authentication(localAuth(invitee, true))).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.checkInAt").exists())
                    .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"));
            mockMvc.perform(post(attendance + "/check-in", tenantId)
                            .with(authentication(localAuth(invitee, true))).with(csrf()))
                    .andExpect(status().isConflict());
            mockMvc.perform(post(attendance + "/check-out", tenantId)
                            .with(authentication(localAuth(invitee, true))).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.checkOutAt").exists());
            mockMvc.perform(post(attendance + "/check-in", tenantId)
                            .with(authentication(localAuth(invitee, true))).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.checkOutAt").doesNotExist());
            mockMvc.perform(post(attendance + "/check-out", tenantId)
                            .with(authentication(localAuth(invitee, true))).with(csrf()))
                    .andExpect(status().isOk());
            mockMvc.perform(get(attendance + "/me", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(jsonPath("$.checkOutAt").exists());
            mockMvc.perform(get(attendance + "/me/history", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.days.length()").value(1))
                    .andExpect(jsonPath("$.days[0].sessions.length()").value(2));
            mockMvc.perform(get(attendance + "/me/history?month=2000-01", tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.days.length()").value(0));
            mockMvc.perform(get(attendance, tenantId)
                            .with(authentication(localAuth(owner, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.entries.length()").value(1))
                    .andExpect(jsonPath("$.entries[0].name").value("Ravi Shah"))
                    .andExpect(jsonPath("$.entries[0].sessions.length()").value(2))
                    .andExpect(jsonPath("$.entries[0].sessions[1].checkOutAt").exists());
            mockMvc.perform(get(attendance, tenantId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post(attendance + "/check-in", tenantId)
                            .with(authentication(localAuth(owner, true))).with(csrf()))
                    .andExpect(status().isForbidden());

            // Only the owner can open and change what the employee entered
            MvcResult members = mockMvc.perform(get("/api/tenants/{id}/members", tenantId)
                            .with(authentication(localAuth(owner, true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].details").doesNotExist())
                    .andReturn();
            String staffId = "";
            for (JsonNode member : objectMapper.readTree(members.getResponse().getContentAsString())) {
                if ("STAFF".equals(member.get("role").asText())) {
                    staffId = member.get("membershipId").asText();
                }
            }
            String changed = "{\"firstName\":\"Ravi\",\"lastName\":\"Shah\",\"address\":\"2 Ring Road\","
                    + "\"block\":\"A\",\"city\":\"Surat\",\"state\":\"Gujarat\",\"pincode\":\"395003\",\"phone\":\"9123456780\"}";
            mockMvc.perform(get("/api/tenants/{id}/members/{m}", tenantId, staffId)
                            .with(authentication(localAuth(owner, true))))
                    .andExpect(jsonPath("$.details.phone").value("9876543210"));
            mockMvc.perform(get("/api/tenants/{id}/members/{m}", tenantId, staffId)
                            .with(authentication(localAuth(invitee, true))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(put("/api/tenants/{id}/members/{m}/details", tenantId, staffId)
                            .with(authentication(localAuth(invitee, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(changed))
                    .andExpect(status().isForbidden());
            mockMvc.perform(put("/api/tenants/{id}/members/{m}/details", tenantId, staffId)
                            .with(authentication(localAuth(owner, true)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(changed))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.details.address").value("2 Ring Road"));
        } finally {
            cleanupTenantsAndUsers(listOfNullable(tenantId, null), userIds);
        }
    }

    private static List<UUID> listOfNullable(UUID a, UUID b) {
        List<UUID> ids = new ArrayList<>();
        if (a != null) {
            ids.add(a);
        }
        if (b != null) {
            ids.add(b);
        }
        return ids;
    }

    private void cleanupTenantsAndUsers(List<UUID> tenantIds, List<UUID> userIds) {
        transactionTemplate.executeWithoutResult(status -> {
            for (UUID tenantId : tenantIds) {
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
                entityManager.createNativeQuery("DELETE FROM attendance WHERE tenant_id = :tenantId")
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

    private AppUser saveCommittedUser(String prefix, String email) {
        return transactionTemplate.execute(status -> appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                email,
                prefix,
                AppUserStatus.ACTIVE)));
    }

    private static Authentication localAuth(AppUser user, boolean emailVerified) {
        Instant now = Instant.now();
        OidcIdToken idToken = OidcIdToken.withTokenValue("test-id-token")
                .subject(user.getCognitoSub())
                .claim("email", user.getEmail())
                .claim("email_verified", emailVerified)
                .claim("name", user.getName())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
        DefaultOidcUser delegate = new DefaultOidcUser(
                AuthorityUtils.createAuthorityList("ROLE_USER"), idToken, "sub");
        CognitoOidcUser principal = new CognitoOidcUser(user.getId(), delegate);
        return new OAuth2AuthenticationToken(
                principal, principal.getAuthorities(), "cognito");
    }
}
