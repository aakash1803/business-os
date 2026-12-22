package com.businessos.order;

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
import java.math.BigDecimal;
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
 * Full-stack MockMvc API integration tests for M11 Orders REST endpoints backed by PostgreSQL 16.
 * Each test creates isolated rows and deletes only its own rows in {@code finally}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
@EnabledIf("isPostgresReachable")
class OrderApiIntegrationTests {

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
    void ordersApiEndToEndLifecycleSnapshotsCapabilitiesRolesValidationAndTenantIsolation()
            throws Exception {
        UUID tenantAId = null;
        UUID tenantBId = null;
        List<UUID> userIds = new ArrayList<>();

        try {
            AppUser owner = saveCommittedUser("m11-api-owner");
            AppUser admin = saveCommittedUser("m11-api-admin");
            AppUser manager = saveCommittedUser("m11-api-manager");
            AppUser staff = saveCommittedUser("m11-api-staff");
            AppUser outsider = saveCommittedUser("m11-api-outsider");
            userIds.addAll(List.of(
                    owner.getId(),
                    admin.getId(),
                    manager.getId(),
                    staff.getId(),
                    outsider.getId()));

            tenantAId = tenantService.createTenant(
                    owner.getId(), new CreateTenantRequest("Lotus Studio", BusinessType.SALON))
                    .tenantId();
            tenantBId = tenantService.createTenant(
                    outsider.getId(), new CreateTenantRequest("Tiffin Hub", BusinessType.TIFFIN))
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

            // 1. Missing/disabled ORDERS capability returns 409 Conflict across order endpoints
            mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerId": "%s",
                                      "items": [{"catalogueItemId": "%s", "quantity": 1}]
                                    }
                                    """.formatted(UUID.randomUUID(), UUID.randomUUID())))
                    .andExpect(status().isConflict());
            mockMvc.perform(get("/api/tenants/{tenantId}/orders/{orderId}", tenantAId, UUID.randomUUID())
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isConflict());
            mockMvc.perform(patch(
                            "/api/tenants/{tenantId}/orders/{orderId}/status",
                            tenantAId,
                            UUID.randomUUID())
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CONFIRMED\"}"))
                    .andExpect(status().isConflict());

            // Enable ORDERS only (CATALOGUE still disabled) -> read works (empty), create blocked (409)
            mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/ORDERS", tenantAId)
                            .with(authentication(localAuth(admin)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":true}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.capability").value("ORDERS"))
                    .andExpect(jsonPath("$.enabled").value(true));

            mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));

            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerId": "%s",
                                      "items": [{"catalogueItemId": "%s", "quantity": 1}]
                                    }
                                    """.formatted(UUID.randomUUID(), UUID.randomUUID())))
                    .andExpect(status().isConflict());

            // Enable CATALOGUE on tenantA and both capabilities on tenantB
            for (UUID tid : List.of(tenantAId, tenantBId)) {
                AppUser actor = tid.equals(tenantAId) ? owner : outsider;
                mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tid)
                                .with(authentication(localAuth(actor)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                        .andExpect(status().isOk());
            }
            mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/ORDERS", tenantBId)
                            .with(authentication(localAuth(outsider)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":true}"))
                    .andExpect(status().isOk());

            // 2. Seed customers and catalogue items via REST APIs
            UUID customerA1 = createCustomer(tenantAId, staff, "PERSON", "Meera Nair");
            UUID customerA2 = createCustomer(tenantAId, staff, "ORGANIZATION", "Studio Corp");
            UUID inactiveCustomerA = createCustomer(tenantAId, staff, "PERSON", "Inactive Client");
            mockMvc.perform(patch("/api/tenants/{tenantId}/customers/{id}/status", tenantAId, inactiveCustomerA)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isOk());

            UUID kwdProduct = createCatalogueItem(
                    tenantAId, manager, "PRODUCT", "Oud Serum", "SRM-01", "1.255", "KWD", "bottle", null, true);
            UUID kwdService = createCatalogueItem(
                    tenantAId, manager, "SERVICE", "Glow Facial", null, "12.000", "KWD", "session", 45, true);
            UUID inrProduct = createCatalogueItem(
                    tenantAId, manager, "PRODUCT", "Veg Tiffin", "TIF-01", "180.50", "INR", "box", null, true);
            UUID jpyService = createCatalogueItem(
                    tenantAId, manager, "SERVICE", "Quick Trim", null, "500", "JPY", "visit", 20, true);
            UUID quoteItem = createCatalogueItem(
                    tenantAId, manager, "SERVICE", "Bridal Quote", null, null, null, null, 90, true);
            UUID unavailableItem = createCatalogueItem(
                    tenantAId, manager, "PRODUCT", "Hidden Oil", "HID-01", "10.000", "KWD", null, null, false);

            UUID customerB = createCustomer(tenantBId, outsider, "PERSON", "Outsider Buyer");
            UUID itemB = createCatalogueItem(
                    tenantBId, outsider, "PRODUCT", "External Pack", "EXT-01", "15.00", "USD", null, null, true);

            // 3. CSRF enforcement on order POST and PATCH
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerA1 + "\",\"items\":[{\"catalogueItemId\":\"" + kwdProduct + "\",\"quantity\":1}]}"))
                    .andExpect(status().isForbidden());

            // 4. Create mixed PRODUCT + SERVICE order while attempting client-controlled spoofed fields
            MvcResult createdResult = mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerId": "%s",
                                      "notes": "  Handle with care  ",
                                      "orderNumber": "SPOOF-999",
                                      "status": "COMPLETED",
                                      "totalAmount": 0.001,
                                      "currencyCode": "USD",
                                      "customerNameSnapshot": "Fake Buyer",
                                      "items": [
                                        {
                                          "catalogueItemId": "%s",
                                          "quantity": 2,
                                          "unitPrice": 0.001,
                                          "lineTotal": 0.002,
                                          "itemName": "Spoofed Item"
                                        },
                                        {
                                          "catalogueItemId": "%s",
                                          "quantity": 1
                                        }
                                      ]
                                    }
                                    """.formatted(customerA1, kwdProduct, kwdService)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.orderNumber").value("ORD-000001"))
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.customerNameSnapshot").value("Meera Nair"))
                    .andExpect(jsonPath("$.customerTypeSnapshot").value("PERSON"))
                    .andExpect(jsonPath("$.currencyCode").value("KWD"))
                    .andExpect(jsonPath("$.notes").value("Handle with care"))
                    .andExpect(jsonPath("$.items", hasSize(2)))
                    .andExpect(jsonPath("$.items[0].lineNumber").value(1))
                    .andExpect(jsonPath("$.items[0].itemType").value("PRODUCT"))
                    .andExpect(jsonPath("$.items[0].itemName").value("Oud Serum"))
                    .andExpect(jsonPath("$.items[0].sku").value("SRM-01"))
                    .andExpect(jsonPath("$.items[0].quantity").value(2))
                    .andExpect(jsonPath("$.items[1].lineNumber").value(2))
                    .andExpect(jsonPath("$.items[1].itemType").value("SERVICE"))
                    .andExpect(jsonPath("$.items[1].durationMinutes").value(45))
                    .andReturn();

            JsonNode createdJson = objectMapper.readTree(createdResult.getResponse().getContentAsString());
            UUID order1Id = UUID.fromString(createdJson.get("id").asText());
            assertThat(createdJson.get("totalAmount").decimalValue()).isEqualByComparingTo("14.510");
            assertThat(createdJson.get("items").get(0).get("unitPrice").decimalValue())
                    .isEqualByComparingTo("1.255");
            assertThat(createdJson.get("items").get(0).get("lineTotal").decimalValue())
                    .isEqualByComparingTo("2.510");
            assertThat(createdJson.get("items").get(1).get("lineTotal").decimalValue())
                    .isEqualByComparingTo("12.000");

            // Create INR and JPY orders (verify currency scale normalization + listing/pagination)
            MvcResult order2Res = mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerId": "%s",
                                      "items": [{"catalogueItemId": "%s", "quantity": 2}]
                                    }
                                    """.formatted(customerA2, inrProduct)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.orderNumber").value("ORD-000002"))
                    .andReturn();
            JsonNode order2Json = objectMapper.readTree(order2Res.getResponse().getContentAsString());
            UUID order2Id = UUID.fromString(order2Json.get("id").asText());
            assertThat(order2Json.get("totalAmount").decimalValue()).isEqualByComparingTo("361.00");

            MvcResult order3Res = mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "customerId": "%s",
                                      "items": [{"catalogueItemId": "%s", "quantity": 3}]
                                    }
                                    """.formatted(customerA1, jpyService)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.orderNumber").value("ORD-000003"))
                    .andReturn();
            JsonNode order3Json = objectMapper.readTree(order3Res.getResponse().getContentAsString());
            UUID order3Id = UUID.fromString(order3Json.get("id").asText());
            assertThat(order3Json.get("totalAmount").decimalValue()).isEqualByComparingTo("1500");

            // 5. Validation, inactive, quote-item, duplicate-item, mixed-currency, cross-tenant rejections
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerA1 + "\",\"items\":[{\"catalogueItemId\":\"" + kwdProduct + "\",\"quantity\":0}]}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{invalid"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerA1 + "\",\"items\":[{\"catalogueItemId\":\"" + quoteItem + "\",\"quantity\":1}]}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerA1 + "\",\"items\":[{\"catalogueItemId\":\"" + kwdProduct + "\",\"quantity\":1},{\"catalogueItemId\":\"" + inrProduct + "\",\"quantity\":1}]}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + inactiveCustomerA + "\",\"items\":[{\"catalogueItemId\":\"" + kwdProduct + "\",\"quantity\":1}]}"))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerA1 + "\",\"items\":[{\"catalogueItemId\":\"" + unavailableItem + "\",\"quantity\":1}]}"))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerB + "\",\"items\":[{\"catalogueItemId\":\"" + kwdProduct + "\",\"quantity\":1}]}"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"" + customerA1 + "\",\"items\":[{\"catalogueItemId\":\"" + itemB + "\",\"quantity\":1}]}"))
                    .andExpect(status().isNotFound());

            // 6. Status transitions & role checks
            // STAFF can progress PENDING -> CONFIRMED -> IN_PROGRESS
            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order1Id)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CONFIRMED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"))
                    .andExpect(jsonPath("$.confirmedAt").isNotEmpty());

            // STAFF cannot cancel -> 403 Forbidden
            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order1Id)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CANCELLED\",\"cancellationReason\":\"Attempt\"}"))
                    .andExpect(status().isForbidden());

            // Missing CSRF on PATCH -> 403
            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order1Id)
                            .with(authentication(localAuth(manager)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"COMPLETED\"}"))
                    .andExpect(status().isForbidden());

            // STAFF completes order1; MANAGER cancels order2; invalid terminal transition returns 409
            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order1Id)
                            .with(authentication(localAuth(staff)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"COMPLETED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.completedAt").isNotEmpty());

            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order2Id)
                            .with(authentication(localAuth(manager)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CANCELLED\",\"cancellationReason\":\"Changed plans\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.cancelledAt").isNotEmpty())
                    .andExpect(jsonPath("$.cancellationReason").value("Changed plans"));

            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order1Id)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CANCELLED\",\"cancellationReason\":\"Too late\"}"))
                    .andExpect(status().isConflict());

            // 7. Pagination, filtering, and search
            mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .param("page", "0")
                            .param("size", "2")
                            .param("sort", "orderNumber,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.content", hasSize(2)))
                    .andExpect(jsonPath("$.content[0].orderNumber").value("ORD-000001"))
                    .andExpect(jsonPath("$.content[1].orderNumber").value("ORD-000002"));

            mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(staff)))
                            .param("status", "CANCELLED")
                            .param("customerId", customerA2.toString())
                            .param("search", "studio"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].orderNumber").value("ORD-000002"));

            // 8. Disable CATALOGUE and verify historical orders & transitions still work while create blocked
            mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantAId)
                            .with(authentication(localAuth(owner)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":false}"))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/tenants/{tenantId}/orders/{orderId}", tenantAId, order1Id)
                            .with(authentication(localAuth(staff))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].itemName").value("Oud Serum"))
                    .andExpect(jsonPath("$.items[0].unitPrice").value(1.255));

            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantAId, order3Id)
                            .with(authentication(localAuth(admin)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CONFIRMED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"));

            // 9. Tenant isolation across orders and list/search
            mockMvc.perform(get("/api/tenants/{tenantId}/orders/{orderId}", tenantBId, order1Id)
                            .with(authentication(localAuth(outsider))))
                    .andExpect(status().isNotFound());
            mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantBId, order3Id)
                            .with(authentication(localAuth(outsider)))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"CONFIRMED\"}"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantAId)
                            .with(authentication(localAuth(outsider))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantBId)
                            .with(authentication(localAuth(outsider))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        } finally {
            cleanupTenantsAndUsers(listOfNullable(tenantAId, tenantBId), userIds);
        }
    }

    private UUID createCustomer(
            UUID tenantId, AppUser actor, String customerType, String displayName)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(localAuth(actor)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerType": "%s",
                                  "displayName": "%s"
                                }
                                """.formatted(customerType, displayName)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(
                objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createCatalogueItem(
            UUID tenantId,
            AppUser actor,
            String itemType,
            String name,
            String sku,
            String priceAmount,
            String currencyCode,
            String unitLabel,
            Integer durationMinutes,
            boolean available)
            throws Exception {
        String body = """
                {
                  "itemType": "%s",
                  "name": "%s",
                  "sku": %s,
                  "priceAmount": %s,
                  "currencyCode": %s,
                  "unitLabel": %s,
                  "durationMinutes": %s,
                  "available": %s
                }
                """.formatted(
                itemType,
                name,
                sku != null ? "\"" + sku + "\"" : "null",
                priceAmount != null ? priceAmount : "null",
                currencyCode != null ? "\"" + currencyCode + "\"" : "null",
                unitLabel != null ? "\"" + unitLabel + "\"" : "null",
                durationMinutes != null ? durationMinutes.toString() : "null",
                available);
        MvcResult result = mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .with(authentication(localAuth(actor)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(
                objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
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
                                "DELETE FROM sales_order_item WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM sales_order WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM tenant_order_counter WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM catalogue_item WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM catalogue_category WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM customer WHERE tenant_id = :tenantId")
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
