package com.businessos.catalogue;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.GlobalExceptionHandler;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.config.SecurityConfig;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.TenantCapabilityController;
import com.businessos.tenant.TenantCapabilityService;
import java.math.BigDecimal;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = {
            TenantCapabilityController.class,
            CatalogueCategoryController.class,
            CatalogueItemController.class
        })
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("webtest")
@TestPropertySource(properties = {
    "app.auth.frontend-origin=http://localhost:5173",
    "app.auth.frontend-url=http://localhost:5173/",
    "app.auth.cognito-domain=https://test.auth.ap-south-1.amazoncognito.com",
    "app.auth.logout-redirect-uri=http://localhost:5173/",
    "app.auth.cookie-secure=false"
})
class CapabilityAndCatalogueWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TenantCapabilityService tenantCapabilityService;

    @MockitoBean
    private CatalogueService catalogueService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void unauthenticatedAndNonLocalPrincipalsReceive401() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();

        mockMvc.perform(get("/api/tenants/{tenantId}/capabilities", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/categories", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantId, itemId)
                        .with(oidcLogin()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch(
                        "/api/tenants/{tenantId}/catalogue/categories/{categoryId}/status",
                        tenantId,
                        categoryId)
                        .with(oidcLogin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(tenantCapabilityService, catalogueService);
    }

    @Test
    void requiresCsrfOnAllMutatingCapabilityAndCatalogueEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/categories", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Meals\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/tenants/{tenantId}/catalogue/categories/{categoryId}", tenantId, categoryId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Meals\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch(
                        "/api/tenants/{tenantId}/catalogue/categories/{categoryId}/status",
                        tenantId,
                        categoryId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemType\":\"PRODUCT\",\"name\":\"Mug\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantId, itemId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemType\":\"PRODUCT\",\"name\":\"Mug\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/tenants/{tenantId}/catalogue/items/{itemId}/status", tenantId, itemId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch(
                        "/api/tenants/{tenantId}/catalogue/items/{itemId}/availability",
                        tenantId,
                        itemId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"available\":false}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tenantCapabilityService, catalogueService);
    }

    @Test
    void validatesRequestDtosSortParametersAndCurrencyPresentationNormalization() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        // Unsupported capability path parameter -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/UNKNOWN_CAP", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isBadRequest());

        // DTO validation catches SERVICE with SKU, PRODUCT with duration, unpaired price/currency, >3 decimals
        mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType": "SERVICE",
                                  "name": "Haircut",
                                  "sku": "SVC-1"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType": "PRODUCT",
                                  "name": "Mug",
                                  "durationMinutes": 30
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType": "PRODUCT",
                                  "name": "Mug",
                                  "priceAmount": 12.50
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType": "PRODUCT",
                                  "name": "Four Decimals",
                                  "priceAmount": 1.2345,
                                  "currencyCode": "KWD"
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Unsupported sort property & negative page fail with 400 before service invocation
        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .param("sort", "unknownField,asc")
                        .with(authentication(auth)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items", tenantId)
                        .param("page", "-1")
                        .with(authentication(auth)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tenantCapabilityService, catalogueService);

        // Presentation normalization keeps JPY at 0 decimals even when DB returns 500.000
        CatalogueItem persistedJpy = new CatalogueItem(
                tenantId, CatalogueItemType.PRODUCT, "Matcha", CatalogueItemStatus.ACTIVE);
        ReflectionTestUtils.setField(persistedJpy, "id", itemId);
        persistedJpy.setPricing(new BigDecimal("500.000"), "JPY");
        when(catalogueService.getItem(userId, tenantId, itemId)).thenReturn(persistedJpy);

        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantId, itemId)
                        .with(authentication(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priceAmount").value(500))
                .andExpect(jsonPath("$.currencyCode").value("JPY"));

        // Service 409, 403, 404, 400 error translations
        when(catalogueService.listCategories(eq(userId), eq(tenantId), any()))
                .thenThrow(new ConflictException("Capability disabled"));
        mockMvc.perform(get("/api/tenants/{tenantId}/catalogue/categories", tenantId)
                        .with(authentication(auth)))
                .andExpect(status().isConflict());

        when(tenantCapabilityService.setCapabilityEnabled(
                userId, tenantId, BusinessCapability.CATALOGUE, true))
                .thenThrow(new AccessDeniedException("Forbidden"));
        mockMvc.perform(put("/api/tenants/{tenantId}/capabilities/CATALOGUE", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());

        when(catalogueService.getItem(userId, tenantId, UUID.fromString("00000000-0000-0000-0000-000000000001")))
                .thenThrow(new ResourceNotFoundException("Catalogue item not found"));
        mockMvc.perform(get(
                        "/api/tenants/{tenantId}/catalogue/items/{itemId}",
                        tenantId,
                        "00000000-0000-0000-0000-000000000001")
                        .with(authentication(auth)))
                .andExpect(status().isNotFound());

        when(tenantCapabilityService.listCapabilities(userId, tenantId))
                .thenReturn(List.of(new TenantCapabilityService.CapabilityResult(
                        BusinessCapability.CATALOGUE, "Products & Services", "desc", false, null)));
        mockMvc.perform(get("/api/tenants/{tenantId}/capabilities", tenantId)
                        .with(authentication(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].capability").value("CATALOGUE"))
                .andExpect(jsonPath("$[0].enabled").value(false));

        when(catalogueService.updateItem(eq(userId), eq(tenantId), eq(itemId), any()))
                .thenThrow(new BadRequestException("Bad currency"));
        mockMvc.perform(put("/api/tenants/{tenantId}/catalogue/items/{itemId}", tenantId, itemId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType": "PRODUCT",
                                  "name": "Matcha",
                                  "priceAmount": 10.00,
                                  "currencyCode": "USD"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    private static Authentication localUserAuth(UUID userId) {
        Instant now = Instant.now();
        OidcIdToken idToken = OidcIdToken.withTokenValue("test-id-token")
                .subject("sub-" + userId)
                .claim("email", "user-" + userId + "@example.com")
                .claim("email_verified", true)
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
