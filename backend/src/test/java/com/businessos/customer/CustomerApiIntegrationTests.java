package com.businessos.customer;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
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
 * Full-stack MockMvc API integration tests backed by PostgreSQL 16.
 * Sets up isolated test users/tenants and deletes only test-created rows in {@code finally}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
@EnabledIf("isPostgresReachable")
class CustomerApiIntegrationTests {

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
    void fullCustomerLifecyclePaginationSearchAddressesNotesAndTags() throws Exception {
        List<UUID> createdUserIds = new ArrayList<>();
        List<UUID> createdTenantIds = new ArrayList<>();
        try {
            var setup = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("api-owner");
                AppUser manager = saveActiveUser("api-manager");
                AppUser staff = saveActiveUser("api-staff");
                AppUser outsider = saveActiveUser("api-outsider");

                UUID tenantA = tenantService.createTenant(
                        owner.getId(), new CreateTenantRequest("Salon Alpha", BusinessType.SALON)).tenantId();
                UUID tenantB = tenantService.createTenant(
                        outsider.getId(), new CreateTenantRequest("Salon Beta", BusinessType.SALON)).tenantId();

                var tenantEntity = tenantRepository.findById(tenantA).orElseThrow();
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantEntity, manager, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE));
                tenantMembershipRepository.saveAndFlush(new TenantMembership(
                        tenantEntity, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));

                return new SetupIds(
                        owner.getId(), manager.getId(), staff.getId(), outsider.getId(), tenantA, tenantB);
            });

            createdUserIds.addAll(
                    List.of(setup.ownerId(), setup.managerId(), setup.staffId(), setup.outsiderId()));
            createdTenantIds.addAll(List.of(setup.tenantA(), setup.tenantB()));

            Authentication ownerAuth = localUserAuth(setup.ownerId());
            Authentication managerAuth = localUserAuth(setup.managerId());
            Authentication staffAuth = localUserAuth(setup.staffId());
            Authentication outsiderAuth = localUserAuth(setup.outsiderId());

            // Unauthenticated -> 401
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA()))
                    .andExpect(status().isUnauthorized());

            // Missing CSRF -> 403
            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerType\":\"PERSON\",\"displayName\":\"No CSRF\"}"))
                    .andExpect(status().isForbidden());

            // STAFF creates two customers -> 201
            MvcResult aliceResult = mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerType": "PERSON",
                                      "displayName": "Alice Shah",
                                      "firstName": "Alice",
                                      "lastName": "Shah",
                                      "email": "ALICE@Example.com",
                                      "phone": "+911111111111"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.email").value("alice@example.com"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andReturn();
            UUID aliceId = extractId(aliceResult);

            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerType": "ORGANIZATION",
                                      "displayName": "Acme Corp",
                                      "email": "ops@acme.io"
                                    }
                                    """))
                    .andExpect(status().isCreated());

            // Invalid payload -> 400
            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerType\":\"PERSON\",\"displayName\":\"Bob\",\"email\":\"bad\"}"))
                    .andExpect(status().isBadRequest());

            // Pagination + search + filter -> 200
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("page", "0")
                            .param("size", "1")
                            .param("sort", "displayName,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].displayName").value("Acme Corp"))
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.totalPages").value(2));

            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("search", "alice")
                            .param("customerType", "PERSON")
                            .param("status", "ACTIVE"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].id").value(aliceId.toString()));

            // Retrieve + update customer -> 200
            mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}", setup.tenantA(), aliceId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.displayName").value("Alice Shah"));

            mockMvc.perform(put("/api/tenants/{tenantId}/customers/{customerId}", setup.tenantA(), aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerType": "PERSON",
                                      "displayName": "Alice Patel",
                                      "firstName": "Alice",
                                      "lastName": "Patel",
                                      "email": "alice@example.com",
                                      "phone": "+912222222222"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.displayName").value("Alice Patel"));

            // Status change: STAFF -> 403, MANAGER -> 200
            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(managerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("INACTIVE"));

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"ACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ACTIVE"));

            // Address creation + update + primary switch
            MvcResult homeResult = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "addressType": "HOME",
                                      "label": "Home",
                                      "addressLine1": "10 MG Road",
                                      "city": "Mumbai",
                                      "countryCode": "in",
                                      "isPrimary": true
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.countryCode").value("IN"))
                    .andExpect(jsonPath("$.isPrimary").value(true))
                    .andReturn();
            UUID homeAddrId = extractId(homeResult);

            MvcResult workResult = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "addressType": "WORK",
                                      "addressLine1": "20 BKC",
                                      "city": "Mumbai",
                                      "countryCode": "IN"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.isPrimary").value(false))
                    .andReturn();
            UUID workAddrId = extractId(workResult);

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses/{addressId}/primary",
                            setup.tenantA(),
                            aliceId,
                            workAddrId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.isPrimary").value(true));

            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses/{addressId}",
                            setup.tenantA(),
                            aliceId,
                            homeAddrId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "addressType": "HOME",
                                      "label": "Updated Home",
                                      "addressLine1": "11 MG Road",
                                      "city": "Pune",
                                      "countryCode": "IN",
                                      "isPrimary": false
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.label").value("Updated Home"))
                    .andExpect(jsonPath("$.city").value("Pune"))
                    .andExpect(jsonPath("$.isPrimary").value(false));

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].id").value(workAddrId.toString()))
                    .andExpect(jsonPath("$[0].isPrimary").value(true))
                    .andExpect(jsonPath("$[1].id").value(homeAddrId.toString()))
                    .andExpect(jsonPath("$[1].isPrimary").value(false));

            // Notes: create, edit, delete (STAFF 403, MANAGER 204)
            MvcResult noteResult = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"content\":\"Prefers weekend appointments\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            UUID noteId = extractId(noteResult);

            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                            setup.tenantA(),
                            aliceId,
                            noteId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"content\":\"Prefers Saturday mornings\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").value("Prefers Saturday mornings"));

            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                            setup.tenantA(),
                            aliceId,
                            noteId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                            setup.tenantA(),
                            aliceId,
                            noteId)
                            .with(authentication(managerAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));

            // Tags: STAFF create -> 403, MANAGER create -> 201, duplicate -> 409
            mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"VIP\"}"))
                    .andExpect(status().isForbidden());

            MvcResult tagResult = mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", setup.tenantA())
                            .with(authentication(managerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"VIP\",\"color\":\"#ffaa00\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.color").value("#FFAA00"))
                    .andReturn();
            UUID tagId = extractId(tagResult);

            mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", setup.tenantA())
                            .with(authentication(managerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"vip\"}"))
                    .andExpect(status().isConflict());

            mockMvc.perform(put("/api/tenants/{tenantId}/customer-tags/{tagId}", setup.tenantA(), tagId)
                            .with(authentication(managerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"VIP Gold\",\"color\":\"#00ffaa\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("VIP Gold"))
                    .andExpect(jsonPath("$.color").value("#00FFAA"));

            mockMvc.perform(get("/api/tenants/{tenantId}/customer-tags", setup.tenantA())
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].name").value("VIP Gold"));

            // Assign tag -> 201, duplicate assignment -> 409, list -> 200, unassign -> 204
            mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tagId\":\"" + tagId + "\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(tagId.toString()))
                    .andExpect(jsonPath("$.name").value("VIP Gold"));

            mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tagId\":\"" + tagId + "\"}"))
                    .andExpect(status().isConflict());

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags",
                            setup.tenantA(),
                            aliceId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)));

            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags/{tagId}",
                            setup.tenantA(),
                            aliceId,
                            tagId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());

            mockMvc.perform(delete("/api/tenants/{tenantId}/customer-tags/{tagId}", setup.tenantA(), tagId)
                            .with(authentication(managerAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());

            // Cross-tenant isolation:
            // Non-member accessing tenantA -> 403
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(outsiderAuth)))
                    .andExpect(status().isForbidden());

            // Member of tenantB querying tenantA customer under tenantB path -> 404
            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}",
                            setup.tenantB(),
                            aliceId)
                            .with(authentication(outsiderAuth)))
                    .andExpect(status().isNotFound());
        } finally {
            cleanupTestData(createdTenantIds, createdUserIds);
        }
    }

    private UUID extractId(MvcResult result) throws Exception {
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }

    private AppUser saveActiveUser(String prefix) {
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE));
    }

    private void cleanupTestData(List<UUID> tenantIds, List<UUID> userIds) {
        if (tenantIds.isEmpty() && userIds.isEmpty()) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            for (UUID tenantId : tenantIds) {
                entityManager.createNativeQuery("DELETE FROM customer_tag_mapping WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer_tag WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer_note WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer_address WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant_configuration WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant_profile WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant_membership WHERE tenant_id = :tenantId")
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

    private record SetupIds(
            UUID ownerId,
            UUID managerId,
            UUID staffId,
            UUID outsiderId,
            UUID tenantA,
            UUID tenantB) {}
}
