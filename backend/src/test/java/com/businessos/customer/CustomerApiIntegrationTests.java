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
 * Full-stack MockMvc API integration tests backed by PostgreSQL 16.
 * Each test creates isolated users/tenants and deletes only its own rows in {@code finally}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class CustomerApiIntegrationTests {

    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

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

    @Test
    void customerCrudAndStatusTransitionsRespectRolePermissions() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("crud");
            Authentication ownerAuth = localUserAuth(setup.ownerId());
            Authentication adminAuth = localUserAuth(setup.adminId());
            Authentication managerAuth = localUserAuth(setup.managerId());
            Authentication staffAuth = localUserAuth(setup.staffId());

            MvcResult createResult = mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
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
                    .andExpect(jsonPath("$.tenantId").value(setup.tenantA().toString()))
                    .andExpect(jsonPath("$.email").value("alice@example.com"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.createdBy").value(setup.staffId().toString()))
                    .andReturn();
            UUID customerId = extractId(createResult);

            // The phone number is the one required field, and names the customer if nothing else does
            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerType\":\"PERSON\",\"phone\":\"9876500000\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.displayName").value("9876500000"))
                    .andExpect(jsonPath("$.addedBy").isNotEmpty());
            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerType\":\"PERSON\",\"displayName\":\"No Phone\"}"))
                    .andExpect(status().isBadRequest());

            // Invalid payload -> 400
            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerType\":\"PERSON\",\"displayName\":\"Bob\",\"email\":\"bad\"}"))
                    .andExpect(status().isBadRequest());

            // Get + Update -> 200
            mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}", setup.tenantA(), customerId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.displayName").value("Alice Shah"));

            mockMvc.perform(put("/api/tenants/{tenantId}/customers/{customerId}", setup.tenantA(), customerId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerType": "ORGANIZATION",
                                      "displayName": "Alice Studio",
                                      "email": "studio@example.com",
                                      "phone": "+912222222222"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.customerType").value("ORGANIZATION"))
                    .andExpect(jsonPath("$.displayName").value("Alice Studio"))
                    .andExpect(jsonPath("$.updatedBy").value(setup.staffId().toString()));

            // Status transitions: STAFF -> 403, MANAGER -> INACTIVE, ADMIN -> ACTIVE, OWNER -> INACTIVE
            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(managerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("INACTIVE"));

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"ACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ACTIVE"));

            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/status",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("INACTIVE"));
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void customerListSupportsPaginationSortingSearchAndFilters() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("list");
            Authentication ownerAuth = localUserAuth(setup.ownerId());
            Authentication staffAuth = localUserAuth(setup.staffId());

            UUID aliceId = createCustomerViaApi(
                    staffAuth, setup.tenantA(), "PERSON", "Alice Patel", "alice@salon.io", "+911001");
            createCustomerViaApi(
                    staffAuth, setup.tenantA(), "ORGANIZATION", "Acme Corp", "ops@acme.io", "+911002");
            UUID zaraId = createCustomerViaApi(
                    staffAuth, setup.tenantA(), "PERSON", "Zara Khan", "zara@salon.io", "+919988");

            // Deactivate Zara for status filter coverage
            mockMvc.perform(patch("/api/tenants/{tenantId}/customers/{customerId}/status", setup.tenantA(), zaraId)
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk());

            // Page 0, size 2, sorted ascending by displayName
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("page", "0")
                            .param("size", "2")
                            .param("sort", "displayName,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(2)))
                    .andExpect(jsonPath("$.content[0].displayName").value("Acme Corp"))
                    .andExpect(jsonPath("$.content[1].displayName").value("Alice Patel"))
                    .andExpect(jsonPath("$.page").value(0))
                    .andExpect(jsonPath("$.size").value(2))
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.first").value(true))
                    .andExpect(jsonPath("$.last").value(false))
                    .andExpect(jsonPath("$.numberOfElements").value(2))
                    .andExpect(jsonPath("$.empty").value(false));

            // Page 1 ascending
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("page", "1")
                            .param("size", "2")
                            .param("sort", "displayName,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].displayName").value("Zara Khan"))
                    .andExpect(jsonPath("$.first").value(false))
                    .andExpect(jsonPath("$.last").value(true));

            // Descending sort
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("page", "0")
                            .param("size", "10")
                            .param("sort", "displayName,desc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].displayName").value("Zara Khan"))
                    .andExpect(jsonPath("$.content[2].displayName").value("Acme Corp"));

            // Search + customerType + status filters
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("search", "alice@salon")
                            .param("customerType", "PERSON")
                            .param("status", "ACTIVE"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].id").value(aliceId.toString()));

            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("search", "+919988")
                            .param("status", "INACTIVE"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].id").value(zaraId.toString()));

            // Invalid pagination bounds -> 400
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("size", "101"))
                    .andExpect(status().isBadRequest());
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void addressCrudAndPrimarySwitchMaintainSinglePrimary() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("addr");
            Authentication staffAuth = localUserAuth(setup.staffId());
            UUID customerId = createCustomerViaApi(
                    staffAuth, setup.tenantA(), "PERSON", "Address Owner", null, null);

            MvcResult homeResult = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses",
                            setup.tenantA(),
                            customerId)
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
                            customerId)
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
                            customerId,
                            workAddrId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.isPrimary").value(true));

            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses/{addressId}",
                            setup.tenantA(),
                            customerId,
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
                            customerId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].id").value(workAddrId.toString()))
                    .andExpect(jsonPath("$[0].isPrimary").value(true))
                    .andExpect(jsonPath("$[1].id").value(homeAddrId.toString()))
                    .andExpect(jsonPath("$[1].isPrimary").value(false));
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void noteCrudAndRoleRestrictedDeletion() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("note");
            Authentication managerAuth = localUserAuth(setup.managerId());
            Authentication staffAuth = localUserAuth(setup.staffId());
            UUID customerId = createCustomerViaApi(
                    staffAuth, setup.tenantA(), "PERSON", "Note Subject", null, null);

            MvcResult noteResult = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"content\":\"Prefers weekend appointments\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.content").value("Prefers weekend appointments"))
                    .andReturn();
            UUID noteId = extractId(noteResult);

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)));

            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                            setup.tenantA(),
                            customerId,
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
                            customerId,
                            noteId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                            setup.tenantA(),
                            customerId,
                            noteId)
                            .with(authentication(managerAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void tagCrudAssignmentUnassignmentAndDuplicateConflicts() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("tag");
            Authentication adminAuth = localUserAuth(setup.adminId());
            Authentication managerAuth = localUserAuth(setup.managerId());
            Authentication staffAuth = localUserAuth(setup.staffId());
            UUID customerId = createCustomerViaApi(
                    staffAuth, setup.tenantA(), "PERSON", "Tagged Customer", null, null);

            // STAFF cannot create tags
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

            // Case-insensitive duplicate tag name -> 409
            mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", setup.tenantA())
                            .with(authentication(managerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"vip\"}"))
                    .andExpect(status().isConflict());

            // STAFF cannot update or delete tags
            mockMvc.perform(put("/api/tenants/{tenantId}/customer-tags/{tagId}", setup.tenantA(), tagId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"VIP Silver\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/api/tenants/{tenantId}/customer-tags/{tagId}", setup.tenantA(), tagId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isForbidden());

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
                            customerId)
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
                            customerId)
                            .with(authentication(staffAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tagId\":\"" + tagId + "\"}"))
                    .andExpect(status().isConflict());

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags",
                            setup.tenantA(),
                            customerId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)));

            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags/{tagId}",
                            setup.tenantA(),
                            customerId,
                            tagId)
                            .with(authentication(staffAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());

            mockMvc.perform(delete("/api/tenants/{tenantId}/customer-tags/{tagId}", setup.tenantA(), tagId)
                            .with(authentication(adminAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void unauthenticatedCsrfAndCrossTenantIsolationReturnExpectedErrors() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("iso");
            Authentication ownerAuthA = localUserAuth(setup.ownerId());
            Authentication outsiderAuthB = localUserAuth(setup.outsiderId());

            UUID customerA = createCustomerViaApi(
                    ownerAuthA, setup.tenantA(), "PERSON", "Tenant A Customer", null, null);
            UUID customerB = createCustomerViaApi(
                    outsiderAuthB, setup.tenantB(), "PERSON", "Tenant B Customer", null, null);

            MvcResult addrResA = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses",
                            setup.tenantA(),
                            customerA)
                            .with(authentication(ownerAuthA))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"addressType\":\"HOME\",\"addressLine1\":\"10 A Rd\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            UUID addressA = extractId(addrResA);

            MvcResult noteResA = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes",
                            setup.tenantA(),
                            customerA)
                            .with(authentication(ownerAuthA))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"content\":\"Private A note\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            UUID noteA = extractId(noteResA);

            MvcResult tagResA = mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", setup.tenantA())
                            .with(authentication(ownerAuthA))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"TagA\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            UUID tagA = extractId(tagResA);

            // Unauthenticated -> 401
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA()))
                    .andExpect(status().isUnauthorized());

            // Missing CSRF -> 403
            mockMvc.perform(post("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(ownerAuthA))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerType\":\"PERSON\",\"displayName\":\"No CSRF\"}"))
                    .andExpect(status().isForbidden());

            // Non-member accessing tenantA -> 403
            mockMvc.perform(get("/api/tenants/{tenantId}/customers", setup.tenantA())
                            .with(authentication(outsiderAuthB)))
                    .andExpect(status().isForbidden());

            // Cross-tenant resource access under tenantB scope -> 404 across customers, addresses, notes, tags
            mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}", setup.tenantB(), customerA)
                            .with(authentication(outsiderAuthB)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/customers/{customerId}/addresses/{addressId}/primary",
                            setup.tenantB(),
                            customerA,
                            addressA)
                            .with(authentication(outsiderAuthB))
                            .with(csrf()))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                            setup.tenantB(),
                            customerA,
                            noteA)
                            .with(authentication(outsiderAuthB))
                            .with(csrf()))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete("/api/tenants/{tenantId}/customer-tags/{tagId}", setup.tenantB(), tagA)
                            .with(authentication(outsiderAuthB))
                            .with(csrf()))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post(
                            "/api/tenants/{tenantId}/customers/{customerId}/tags",
                            setup.tenantB(),
                            customerB)
                            .with(authentication(outsiderAuthB))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tagId\":\"" + tagA + "\"}"))
                    .andExpect(status().isNotFound());
        } finally {
            cleanupTestSetup(setup);
        }
    }

    private UUID createCustomerViaApi(
            Authentication auth,
            UUID tenantId,
            String customerType,
            String displayName,
            String email,
            String phone)
            throws Exception {
        String payload = objectMapper.writeValueAsString(new CreateCustomerRequest(
                CustomerType.valueOf(customerType), displayName, null, null, email,
                phone != null ? phone : "+910000000000"));
        MvcResult result = mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result);
    }

    private UUID extractId(MvcResult result) throws Exception {
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }

    private TestSetup createTestSetup(String prefix) {
        return transactionTemplate.execute(status -> {
            AppUser owner = saveActiveUser(prefix + "-owner");
            AppUser admin = saveActiveUser(prefix + "-admin");
            AppUser manager = saveActiveUser(prefix + "-manager");
            AppUser staff = saveActiveUser(prefix + "-staff");
            AppUser outsider = saveActiveUser(prefix + "-outsider");

            UUID tenantA = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Salon A " + prefix, BusinessType.SALON)).tenantId();
            UUID tenantB = tenantService.createTenant(
                    outsider.getId(), new CreateTenantRequest("Salon B " + prefix, BusinessType.SALON)).tenantId();

            var tenantEntity = tenantRepository.findById(tenantA).orElseThrow();
            tenantMembershipRepository.saveAndFlush(new TenantMembership(
                    tenantEntity, admin, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));
            tenantMembershipRepository.saveAndFlush(new TenantMembership(
                    tenantEntity, manager, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));
            tenantMembershipRepository.saveAndFlush(new TenantMembership(
                    tenantEntity, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));
            com.businessos.tenant.TestRoles.grant(jdbcTemplate, com.businessos.tenant.Permission.RECORDS_MANAGE, admin.getId(), manager.getId());

            return new TestSetup(
                    owner.getId(),
                    admin.getId(),
                    manager.getId(),
                    staff.getId(),
                    outsider.getId(),
                    tenantA,
                    tenantB);
        });
    }

    private AppUser saveActiveUser(String prefix) {
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE));
    }

    private void cleanupTestSetup(TestSetup setup) {
        if (setup == null) {
            return;
        }
        List<UUID> tenantIds = List.of(setup.tenantA(), setup.tenantB());
        List<UUID> userIds = List.of(
                setup.ownerId(), setup.adminId(), setup.managerId(), setup.staffId(), setup.outsiderId());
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

    private record TestSetup(
            UUID ownerId,
            UUID adminId,
            UUID managerId,
            UUID staffId,
            UUID outsiderId,
            UUID tenantA,
            UUID tenantB) {}
}
