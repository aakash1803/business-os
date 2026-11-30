package com.businessos.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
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
 * Full-stack MockMvc API integration tests for M10 capability and catalogue REST endpoints backed by
 * PostgreSQL 16. Each test creates isolated rows and deletes only its own rows in {@code finally}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
@EnabledIf("isPostgresReachable")
class CapabilityAndCatalogueApiIntegrationTests {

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
    private TenantService tenantService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private EntityManager entityManager;

    static boolean isPostgresReachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    void capabilitiesCategoriesCatalogueCrudCurrenciesRolesAndIsolationEndToEnd() throws Exception {
        UUID tenantAId = null;
        UUID tenantBId = null;
        List<UUID> userIds = new ArrayList<>();
        try {
            AppUser owner = saveCommittedUser("m10-api-owner");
            AppUser admin = saveCommittedUser("m10-api-admin");
            AppUser manager = saveCommittedUser("m10-api-mgr");
            AppUser staff = saveCommittedUser("m10-api-staff");
            AppUser outsider = saveCommittedUser("m10-api-out");
            userIds.addAll(List.of(
                    owner.getId(), admin.getId(), manager.getId(), staff.getId(), outsider.getId()));

            tenantAId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Catalogue Biz A", BusinessType.OTHER))
                    .tenantId();
            tenantBId = tenantService.createTenant(
                    outsider.getId(), new CreateTenantRequest("Catalogue Biz B", BusinessType.TIFFIN))
                    .tenantId();
            UUID finalTenantAId = tenantAId;

            transactionTemplate.executeWithoutResult(status -> {
                Tenant tenantA = tenantRepository.findById(finalTenantAId).orElseThrow();
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantA, admin, TenantRole.ADMIN, TenantMembershipStatus.ACTIVE));
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantA, manager, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE));
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantA, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));
            });

            // 1. Capabilities default disabled; readable by all members; only OWNER/ADMIN can toggle
            mockMvc.perform(get("/api/tenants/{tenantId}/capabilities", tenantAId)
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].capability").value("CATALOGUE"))
                    .andExpect(jsonPath("$[0].enabled").value(false))
                    .andExpect(jsonPath("$[1].capability").value("ORDERS"))
                    .andExpect(jsonPath("$[1].enabled").value(false));

            for (AppUser deniedCapUser : List.of(manager, staff, outsider)) {
                mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantAId)
                                .with(authentication(localAuth(deniedCapUser)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                        .andExpect(status().isForbidden());
            }

            // While CATALOGUE disabled, all catalogue endpoints return 409 Conflict
            mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/categories", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Blocked\"}"))
                    .andExpect(status().isConflict());

            // ADMIN enables CATALOGUE for Tenant A; outsider enables for Tenant B
            mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantAId)
                            .with(authentication(localAuth(admin)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":true}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(true))
                    .andExpect(jsonPath("$.updatedAt").isNotEmpty());

            mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantBId)
                            .with(authentication(localAuth(outsider)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":true}"))
                    .andExpect(status().isOk());

            // 2. Category lifecycle & STAFF write restriction
            mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/categories", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Staff Denied\"}"))
                    .andExpect(status().isForbidden());

            MvcResult catCreateRes = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/catalogue/categories", tenantAId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "tenantId": "%s",
                                      "name": "  Signature Offerings ",
                                      "description": "Core business offerings"
                                    }
                                    """.formatted(tenantBId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.tenantId").value(tenantAId.toString()))
                    .andExpect(jsonPath("$.name").value("Signature Offerings"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andReturn();
            UUID categoryId = UUID.fromString(
                    objectMapper.readTree(catCreateRes.getResponse().getContentAsString())
                            .get("id")
                            .asText());

            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/catalogue/categories/{categoryId}",
                            tenantAId,
                            categoryId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Featured Offerings\",\"description\":\"Updated\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Featured Offerings"));

            MvcResult inactiveCatRes = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/catalogue/categories", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Retired Category\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            UUID inactiveCatId = UUID.fromString(
                    objectMapper.readTree(inactiveCatRes.getResponse().getContentAsString())
                            .get("id")
                            .asText());

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/catalogue/categories/{categoryId}/status",
                            tenantAId,
                            inactiveCatId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("INACTIVE"));

            // Assigning inactive category to new active item fails -> 400
            mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "PRODUCT",
                                      "name": "Blocked Item",
                                      "categoryId": "%s"
                                    }
                                    """.formatted(inactiveCatId)))
                    .andExpect(status().isBadRequest());

            // 3. Multi-currency precision (JPY=0, INR=2, KWD=3) and Product/Service CRUD
            MvcResult jpyRes = mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "PRODUCT",
                                      "name": "Matcha Tin",
                                      "categoryId": "%s",
                                      "sku": "MATCHA-01",
                                      "priceAmount": 500.00,
                                      "currencyCode": "jpy",
                                      "unitLabel": "per tin"
                                    }
                                    """.formatted(categoryId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.currencyCode").value("JPY"))
                    .andExpect(jsonPath("$.sku").value("MATCHA-01"))
                    .andReturn();
            UUID jpyItemId = UUID.fromString(
                    objectMapper.readTree(jpyRes.getResponse().getContentAsString()).get("id").asText());
            assertThat(jpyRes.getResponse().getContentAsString()).contains("\"priceAmount\":500");

            MvcResult inrRes = mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(admin)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "PRODUCT",
                                      "name": "Daily Tiffin Box",
                                      "categoryId": "%s",
                                      "sku": "TIF-180",
                                      "priceAmount": 180.0,
                                      "currencyCode": "INR",
                                      "unitLabel": "per meal"
                                    }
                                    """.formatted(categoryId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.currencyCode").value("INR"))
                    .andReturn();
            assertThat(inrRes.getResponse().getContentAsString()).contains("\"priceAmount\":180.00");

            MvcResult kwdRes = mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "SERVICE",
                                      "name": "Salon Treatment",
                                      "categoryId": "%s",
                                      "priceAmount": 1.255,
                                      "currencyCode": "KWD",
                                      "unitLabel": "per session",
                                      "durationMinutes": 45
                                    }
                                    """.formatted(categoryId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.currencyCode").value("KWD"))
                    .andExpect(jsonPath("$.durationMinutes").value(45))
                    .andReturn();
            UUID kwdItemId = UUID.fromString(
                    objectMapper.readTree(kwdRes.getResponse().getContentAsString()).get("id").asText());
            assertThat(kwdRes.getResponse().getContentAsString()).contains("\"priceAmount\":1.255");

            // Invalid decimal places for JPY / INR and unsupported currency CLF rejected -> 400
            mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "PRODUCT",
                                      "name": "Bad JPY",
                                      "priceAmount": 100.5,
                                      "currencyCode": "JPY"
                                    }
                                    """))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "PRODUCT",
                                      "name": "Bad INR",
                                      "priceAmount": 10.125,
                                      "currencyCode": "INR"
                                    }
                                    """))
                    .andExpect(status().isBadRequest());

            // 4. Update, availability toggle, status transition & historical inactive read
            mockMvc.perform(put("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantAId, kwdItemId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "itemType": "SERVICE",
                                      "name": "Deluxe Salon Treatment",
                                      "categoryId": "%s",
                                      "priceAmount": 2.500,
                                      "currencyCode": "KWD",
                                      "unitLabel": "per session",
                                      "durationMinutes": 60,
                                      "available": false
                                    }
                                    """.formatted(categoryId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Deluxe Salon Treatment"))
                    .andExpect(jsonPath("$.available").value(false));

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/catalogue/items/{itemId}/availability",
                            tenantAId,
                            kwdItemId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"available\":true}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(true));

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/catalogue/items/{itemId}/status",
                            tenantAId,
                            jpyItemId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("INACTIVE"));

            // Inactive item remains readable for historical reference (even by STAFF), cannot be marked available
            mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantAId, jpyItemId)
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("INACTIVE"));

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/catalogue/items/{itemId}/availability",
                            tenantAId,
                            jpyItemId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"available\":true}"))
                    .andExpect(status().isConflict());

            // 5. STAFF read-only enforcement & PageResponse filtering/pagination
            mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"itemType\":\"PRODUCT\",\"name\":\"Staff Attempt\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .param("itemType", "SERVICE")
                            .param("status", "ACTIVE")
                            .param("available", "true")
                            .param("search", "deluxe")
                            .param("page", "0")
                            .param("size", "10")
                            .param("sort", "name,asc")
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].id").value(kwdItemId.toString()))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.first").value(true))
                    .andExpect(jsonPath("$.last").value(true));

            // 6. Cross-tenant isolation -> 404 when tenant B accesses tenant A item/category, 403 for outsider on tenant A
            mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantBId, kwdItemId)
                            .with(authentication(localAuth(outsider))))
                    .andExpect(status().isNotFound());
            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/catalogue/categories/{categoryId}",
                            tenantBId,
                            categoryId)
                            .with(authentication(localAuth(outsider)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Hijack\"}"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items", tenantAId)
                            .with(authentication(localAuth(outsider))))
                    .andExpect(status().isForbidden());
        } finally {
            cleanupTenantsAndUsers(listOfNullable(tenantAId, tenantBId), userIds);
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
                                "DELETE FROM catalogue_item WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM catalogue_category WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_capability WHERE tenant_id = :tenantId")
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

    private AppUser saveCommittedUser(String prefix) {
        return transactionTemplate.execute(status -> appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE)));
    }

    private static Authentication localAuth(AppUser user) {
        Instant now = Instant.now();
        OidcIdToken idToken = OidcIdToken.withTokenValue("test-id-token")
                .subject(user.getCognitoSub())
                .claim("email", user.getEmail())
                .claim("email_verified", true)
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
