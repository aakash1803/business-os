package com.businessos.customer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.auth.CognitoOidcUser;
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

@WebMvcTest(controllers = {
    CustomerController.class,
    CustomerAddressController.class,
    CustomerNoteController.class,
    CustomerTagController.class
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
class CustomerWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerService customerService;

    @MockitoBean
    private CustomerAddressService customerAddressService;

    @MockitoBean
    private CustomerNoteService customerNoteService;

    @MockitoBean
    private CustomerTagService customerTagService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void unauthenticatedAndNonLocalPrincipalsReceive401() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        mockMvc.perform(get("/api/tenants/{tenantId}/customers", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"displayName\":\"Alice\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}/addresses", tenantId, customerId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}/notes", tenantId, customerId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/customer-tags", tenantId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/tenants/{tenantId}/customers", tenantId).with(oidcLogin()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(
                customerService, customerAddressService, customerNoteService, customerTagService);
    }

    @Test
    void unsafeMethodsWithoutCsrfTokenReceive403() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID entityId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"displayName\":\"Alice\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/tenants/{tenantId}/customers/{customerId}", tenantId, customerId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"displayName\":\"Alice\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/tenants/{tenantId}/customers/{customerId}/status", tenantId, customerId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(
                        "/api/tenants/{tenantId}/customers/{customerId}/addresses/{addressId}/primary",
                        tenantId,
                        customerId,
                        entityId)
                        .with(authentication(auth)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(
                        "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                        tenantId,
                        customerId,
                        entityId)
                        .with(authentication(auth)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/tenants/{tenantId}/customer-tags/{tagId}", tenantId, entityId)
                        .with(authentication(auth)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(
                        "/api/tenants/{tenantId}/customers/{customerId}/tags/{tagId}",
                        tenantId,
                        customerId,
                        entityId)
                        .with(authentication(auth)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                customerService, customerAddressService, customerNoteService, customerTagService);
    }

    @Test
    void invalidRequestBodiesAndPaginationBoundsReturn400() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        // Blank display name -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"displayName\":\"   \"}"))
                .andExpect(status().isBadRequest());

        // Invalid email -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"displayName\":\"Alice\",\"email\":\"bad\"}"))
                .andExpect(status().isBadRequest());

        // Invalid status enum -> 400
        mockMvc.perform(patch("/api/tenants/{tenantId}/customers/{customerId}/status", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ARCHIVED\"}"))
                .andExpect(status().isBadRequest());

        // Invalid pagination bounds & unsupported sort property -> 400
        mockMvc.perform(get("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .param("size", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .param("sort", "tenantId,asc"))
                .andExpect(status().isBadRequest());

        // Invalid address countryCode & blank addressLine1 -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/addresses", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressType\":\"HOME\",\"addressLine1\":\"123 Main\",\"countryCode\":\"ZZ\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/addresses", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressType\":\"HOME\",\"addressLine1\":\"  \"}"))
                .andExpect(status().isBadRequest());

        // Blank note -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/notes", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"  \"}"))
                .andExpect(status().isBadRequest());

        // Invalid tag color & missing tagId -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"VIP\",\"color\":\"red\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/tags", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(
                customerService, customerAddressService, customerNoteService, customerTagService);
    }

    @Test
    void customerEndpointsMapResponsesAndIgnoreClientAuditOrTenantFields() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID pathTenantId = UUID.randomUUID();
        UUID spoofedTenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        Customer created = buildCustomer(
                customerId, pathTenantId, CustomerType.PERSON, "Alice Shah", CustomerStatus.ACTIVE, userId);

        when(customerService.createCustomer(
                userId,
                pathTenantId,
                CustomerType.PERSON,
                "Alice Shah",
                "Alice",
                "Shah",
                "alice@example.com",
                "+919999999999"))
                .thenReturn(created);

        mockMvc.perform(post("/api/tenants/{tenantId}/customers", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "id": "%s",
                                  "tenantId": "%s",
                                  "status": "INACTIVE",
                                  "customerType": "PERSON",
                                  "displayName": "Alice Shah",
                                  "firstName": "Alice",
                                  "lastName": "Shah",
                                  "email": "alice@example.com",
                                  "phone": "+919999999999"
                                }
                                """.formatted(UUID.randomUUID(), spoofedTenantId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(customerId.toString()))
                .andExpect(jsonPath("$.tenantId").value(pathTenantId.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.displayName").value("Alice Shah"));

        verify(customerService).createCustomer(
                userId,
                pathTenantId,
                CustomerType.PERSON,
                "Alice Shah",
                "Alice",
                "Shah",
                "alice@example.com",
                "+919999999999");

        Pageable expectedPageable = PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(customerService.listCustomers(
                eq(userId),
                eq(pathTenantId),
                eq(CustomerType.PERSON),
                eq(CustomerStatus.ACTIVE),
                eq("alice"),
                eq(expectedPageable)))
                .thenReturn(new PageImpl<>(List.of(created), expectedPageable, 11));

        mockMvc.perform(get("/api/tenants/{tenantId}/customers", pathTenantId)
                        .with(authentication(localUserAuth(userId)))
                        .param("page", "1")
                        .param("size", "10")
                        .param("sort", "createdAt,desc")
                        .param("search", "alice")
                        .param("customerType", "PERSON")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(customerId.toString()))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(10));
    }

    @Test
    void serviceExceptionsMapToExpectedHttpStatuses() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        when(customerService.deactivateCustomer(userId, tenantId, customerId))
                .thenThrow(new AccessDeniedException("Role not permitted"));
        when(customerService.getCustomer(userId, tenantId, customerId))
                .thenThrow(new ResourceNotFoundException("Customer not found"));
        when(customerTagService.createTag(userId, tenantId, "VIP", null))
                .thenThrow(new ConflictException("Customer tag with this name already exists"));

        mockMvc.perform(patch("/api/tenants/{tenantId}/customers/{customerId}/status", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}", tenantId, customerId)
                        .with(authentication(auth)))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"VIP\"}"))
                .andExpect(status().isConflict());
    }

    private static Customer buildCustomer(
            UUID id,
            UUID tenantId,
            CustomerType type,
            String displayName,
            CustomerStatus status,
            UUID actorId) {
        Customer customer = new Customer(tenantId, type, displayName, status);
        Instant now = Instant.now();
        ReflectionTestUtils.setField(customer, "id", id);
        ReflectionTestUtils.setField(customer, "createdAt", now);
        ReflectionTestUtils.setField(customer, "createdBy", actorId);
        ReflectionTestUtils.setField(customer, "updatedAt", now);
        ReflectionTestUtils.setField(customer, "updatedBy", actorId);
        customer.setEmail("alice@example.com");
        customer.setPhone("+919999999999");
        customer.setFirstName("Alice");
        customer.setLastName("Shah");
        return customer;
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
