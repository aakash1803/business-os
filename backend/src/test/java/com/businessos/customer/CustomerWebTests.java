package com.businessos.customer;

import static org.mockito.ArgumentMatchers.eq;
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
    private CustomerAuthorNames customerAuthorNames;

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
                        .content("{\"customerType\":\"PERSON\",\"phone\":\"9876543210\",\"displayName\":\"Alice\"}"))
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
                        .content("{\"customerType\":\"PERSON\",\"phone\":\"9876543210\",\"displayName\":\"Alice\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/tenants/{tenantId}/customers/{customerId}", tenantId, customerId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"phone\":\"9876543210\",\"displayName\":\"Alice\"}"))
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
                        .content("{\"customerType\":\"PERSON\",\"displayName\":\"Alice\",\"phone\":\"   \"}"))
                .andExpect(status().isBadRequest());

        // Invalid email -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/customers", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerType\":\"PERSON\",\"phone\":\"9876543210\",\"displayName\":\"Alice\",\"email\":\"bad\"}"))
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
    void customerEndpointsMapPageResponseAndIgnoreSpoofedFields() throws Exception {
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
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.numberOfElements").value(1))
                .andExpect(jsonPath("$.empty").value(false));
    }

    @Test
    void addressNoteAndTagEndpointsMapDtosAndStatusCodes() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        UUID tagId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        Customer customer = buildCustomer(
                customerId, tenantId, CustomerType.PERSON, "Alice", CustomerStatus.ACTIVE, userId);
        CustomerAddress address = buildAddress(addressId, customer, AddressType.HOME, true, userId);
        CustomerNote note = buildNote(noteId, customer, "Important note", userId);
        CustomerTag tag = buildTag(tagId, tenantId, "VIP", "#FF00AA", userId);
        CustomerTagMapping mapping = new CustomerTagMapping(customer, tag);

        when(customerAddressService.addAddress(
                userId, tenantId, customerId, AddressType.HOME,
                "Home", "1 Main", null, "Mumbai", "MH", "400001", "IN", true))
                .thenReturn(address);
        when(customerAddressService.listAddresses(userId, tenantId, customerId))
                .thenReturn(List.of(address));
        when(customerNoteService.createNote(userId, tenantId, customerId, "Important note"))
                .thenReturn(note);
        when(customerNoteService.listNotes(userId, tenantId, customerId))
                .thenReturn(List.of(note));
        when(customerTagService.createTag(userId, tenantId, "VIP", "#FF00AA"))
                .thenReturn(tag);
        when(customerTagService.assignTagToCustomer(userId, tenantId, customerId, tagId))
                .thenReturn(mapping);
        when(customerTagService.listCustomerTags(userId, tenantId, customerId))
                .thenReturn(List.of(tag));

        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/addresses", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "addressType": "HOME",
                                  "label": "Home",
                                  "addressLine1": "1 Main",
                                  "city": "Mumbai",
                                  "state": "MH",
                                  "postalCode": "400001",
                                  "countryCode": "IN",
                                  "isPrimary": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(addressId.toString()))
                .andExpect(jsonPath("$.isPrimary").value(true));

        mockMvc.perform(get("/api/tenants/{tenantId}/customers/{customerId}/addresses", tenantId, customerId)
                        .with(authentication(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(addressId.toString()));

        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/notes", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Important note\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(noteId.toString()))
                .andExpect(jsonPath("$.content").value("Important note"));

        mockMvc.perform(delete(
                        "/api/tenants/{tenantId}/customers/{customerId}/notes/{noteId}",
                        tenantId,
                        customerId,
                        noteId)
                        .with(authentication(auth))
                        .with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/tenants/{tenantId}/customer-tags", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"VIP\",\"color\":\"#FF00AA\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(tagId.toString()));

        mockMvc.perform(post("/api/tenants/{tenantId}/customers/{customerId}/tags", tenantId, customerId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tagId\":\"" + tagId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(tagId.toString()))
                .andExpect(jsonPath("$.name").value("VIP"));

        mockMvc.perform(delete(
                        "/api/tenants/{tenantId}/customers/{customerId}/tags/{tagId}",
                        tenantId,
                        customerId,
                        tagId)
                        .with(authentication(auth))
                        .with(csrf()))
                .andExpect(status().isNoContent());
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
        stampAudit(customer, id, actorId);
        customer.setEmail("alice@example.com");
        customer.setPhone("+919999999999");
        customer.setFirstName("Alice");
        customer.setLastName("Shah");
        return customer;
    }

    private static CustomerAddress buildAddress(
            UUID id, Customer customer, AddressType type, boolean primary, UUID actorId) {
        CustomerAddress address = new CustomerAddress(customer, type, "1 Main", primary);
        stampAudit(address, id, actorId);
        address.setLabel("Home");
        address.setCity("Mumbai");
        address.setState("MH");
        address.setPostalCode("400001");
        address.setCountryCode("IN");
        return address;
    }

    private static CustomerNote buildNote(UUID id, Customer customer, String content, UUID actorId) {
        CustomerNote note = new CustomerNote(customer, content);
        stampAudit(note, id, actorId);
        return note;
    }

    private static CustomerTag buildTag(
            UUID id, UUID tenantId, String name, String color, UUID actorId) {
        CustomerTag tag = new CustomerTag(tenantId, name, color);
        stampAudit(tag, id, actorId);
        return tag;
    }

    private static void stampAudit(Object entity, UUID id, UUID actorId) {
        Instant now = Instant.now();
        ReflectionTestUtils.setField(entity, "id", id);
        ReflectionTestUtils.setField(entity, "createdAt", now);
        ReflectionTestUtils.setField(entity, "createdBy", actorId);
        ReflectionTestUtils.setField(entity, "updatedAt", now);
        ReflectionTestUtils.setField(entity, "updatedBy", actorId);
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
