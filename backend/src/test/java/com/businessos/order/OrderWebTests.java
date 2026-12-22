package com.businessos.order;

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
import com.businessos.catalogue.CatalogueItemType;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.GlobalExceptionHandler;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.config.SecurityConfig;
import com.businessos.customer.CustomerType;
import com.businessos.order.OrderService.CreateOrderInput;
import com.businessos.order.OrderService.OrderDetails;
import com.businessos.order.OrderService.OrderItemInput;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OrderController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("webtest")
@TestPropertySource(properties = {
    "app.auth.frontend-origin=http://localhost:5173",
    "app.auth.frontend-url=http://localhost:5173/",
    "app.auth.cognito-domain=https://test.auth.ap-south-1.amazoncognito.com",
    "app.auth.logout-redirect-uri=http://localhost:5173/",
    "app.auth.cookie-secure=false"
})
class OrderWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void unauthenticatedAndNonLocalPrincipalsReceive401() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/orders/{orderId}", tenantId, orderId)
                        .with(oidcLogin()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantId, orderId)
                        .with(oidcLogin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(orderService);
    }

    @Test
    void requiresCsrfOnMutatingOrderEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantId, orderId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(orderService);
    }

    @Test
    void validatesPayloadsPaginationAndSortParametersAndMapsDomainExceptions() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        // Missing customerId & empty items
        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[]}"))
                .andExpect(status().isBadRequest());

        // Zero quantity rejected by Bean Validation
        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "%s",
                                  "items": [{"catalogueItemId": "%s", "quantity": 0}]
                                }
                                """.formatted(customerId, itemId)))
                .andExpect(status().isBadRequest());

        // Malformed JSON
        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest());

        // Missing target status
        mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantId, orderId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        // Invalid pagination & unsupported sort
        mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .param("sort", "unknownColumn,desc"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(orderService);

        // Service 409/403/404/400 translations
        when(orderService.listOrders(eq(userId), eq(tenantId), any(), any(), any(), any()))
                .thenThrow(new ConflictException("Orders capability is disabled"));
        mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth)))
                .andExpect(status().isConflict());

        when(orderService.getOrder(userId, tenantId, orderId))
                .thenThrow(new ResourceNotFoundException("Order not found"));
        mockMvc.perform(get("/api/tenants/{tenantId}/orders/{orderId}", tenantId, orderId)
                        .with(authentication(auth)))
                .andExpect(status().isNotFound());

        when(orderService.updateOrderStatus(
                userId, tenantId, orderId, OrderStatus.CANCELLED, "Customer request"))
                .thenThrow(new AccessDeniedException("STAFF cannot cancel orders"));
        mockMvc.perform(patch("/api/tenants/{tenantId}/orders/{orderId}/status", tenantId, orderId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\",\"cancellationReason\":\"Customer request\"}"))
                .andExpect(status().isForbidden());

        when(orderService.createOrder(eq(userId), eq(tenantId), any()))
                .thenThrow(new BadRequestException("Quote-based item cannot be ordered"));
        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "%s",
                                  "items": [{"catalogueItemId": "%s", "quantity": 1}]
                                }
                                """.formatted(customerId, itemId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ignoresSpoofedClientPricingAndSnapshotFieldsAndMapsPageResponses() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        SalesOrder order = new SalesOrder(
                tenantId,
                "ORD-000001",
                customerId,
                "Real Customer",
                CustomerType.PERSON,
                OrderStatus.PENDING,
                "KWD",
                new BigDecimal("2.510"));
        ReflectionTestUtils.setField(order, "id", orderId);
        ReflectionTestUtils.setField(order, "createdAt", Instant.parse("2026-12-01T09:00:00Z"));
        ReflectionTestUtils.setField(order, "updatedAt", Instant.parse("2026-12-01T09:00:00Z"));

        SalesOrderItem line = new SalesOrderItem(
                tenantId,
                orderId,
                1,
                itemId,
                CatalogueItemType.PRODUCT,
                "Real Serum",
                "Desc",
                "SRM-01",
                "bottle",
                null,
                new BigDecimal("1.255"),
                "KWD",
                2);
        ReflectionTestUtils.setField(line, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(line, "createdAt", Instant.parse("2026-12-01T09:00:00Z"));
        ReflectionTestUtils.setField(line, "updatedAt", Instant.parse("2026-12-01T09:00:00Z"));

        CreateOrderInput expectedInput = new CreateOrderInput(
                customerId, "Priority", List.of(new OrderItemInput(itemId, 2)));
        when(orderService.createOrder(userId, tenantId, expectedInput))
                .thenReturn(new OrderDetails(order, List.of(line)));

        mockMvc.perform(post("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "id": "%s",
                                  "tenantId": "%s",
                                  "orderNumber": "HACK-999",
                                  "status": "COMPLETED",
                                  "currencyCode": "USD",
                                  "totalAmount": 0.01,
                                  "customerNameSnapshot": "Spoofed Customer",
                                  "customerId": "%s",
                                  "notes": "  Priority  ",
                                  "items": [{
                                    "catalogueItemId": "%s",
                                    "quantity": 2,
                                    "unitPrice": 0.01,
                                    "lineTotal": 0.02,
                                    "itemName": "Spoofed Item"
                                  }]
                                }
                                """.formatted(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                customerId,
                                itemId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(orderId.toString()))
                .andExpect(jsonPath("$.tenantId").value(tenantId.toString()))
                .andExpect(jsonPath("$.orderNumber").value("ORD-000001"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.currencyCode").value("KWD"))
                .andExpect(jsonPath("$.totalAmount").value(2.51))
                .andExpect(jsonPath("$.customerNameSnapshot").value("Real Customer"))
                .andExpect(jsonPath("$.items[0].itemName").value("Real Serum"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(1.255))
                .andExpect(jsonPath("$.items[0].lineTotal").value(2.51));

        verify(orderService).createOrder(userId, tenantId, expectedInput);

        Pageable expectedPageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.ASC, "orderNumber"));
        when(orderService.listOrders(userId, tenantId, OrderStatus.PENDING, customerId, "ORD", expectedPageable))
                .thenReturn(new PageImpl<>(List.of(order), expectedPageable, 6));

        mockMvc.perform(get("/api/tenants/{tenantId}/orders", tenantId)
                        .with(authentication(auth))
                        .param("page", "1")
                        .param("size", "5")
                        .param("sort", "orderNumber,asc")
                        .param("status", "PENDING")
                        .param("customerId", customerId.toString())
                        .param("search", "ORD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].orderNumber").value("ORD-000001"));
    }

    private static Authentication localUserAuth(UUID userId) {
        Instant now = Instant.now();
        OidcIdToken idToken = OidcIdToken.withTokenValue("webtest-id-token")
                .subject("sub-" + userId)
                .claim("email", "user@businessos.io")
                .claim("email_verified", true)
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
