package com.businessos.lead;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.transaction.support.TransactionTemplate;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Upload, duplicate, assignment and access rules for leads, over HTTP against PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class LeadApiIntegrationTests {

    private static final String LEADS = "/api/tenants/{id}/leads";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TransactionTemplate transactionTemplate;

    @Test
    void ownerUploadsAndAssignsAndEmployeesSeeOnlyTheirOwn() throws Exception {
        AppUser owner = saveCommittedUser("lead-owner", "lead-owner@businessos.io");
        AppUser first = saveCommittedUser("lead-a", "lead-a@businessos.io");
        AppUser second = saveCommittedUser("lead-b", "lead-b@businessos.io");
        UUID tenantId = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Lead Co", BusinessType.OTHER))
                .tenantId();
        UUID firstMember = addStaff(tenantId, first);
        addStaff(tenantId, second);

        // A customer typed in earlier, in another style, is linked rather than duplicated.
        JsonNode existing = send(owner, post("/api/tenants/{id}/customers", tenantId),
                "{\"customerType\":\"PERSON\",\"displayName\":\"Asha\",\"phone\":\"098765 00001\"}", 201);

        String upload = "{\"numbers\":\"9876500001\\n+91 98765-00002, 9876500003\\n9876500002\\nhello\"}";
        JsonNode result = send(owner, post(LEADS + "/import", tenantId), upload, 200);
        assertThat(result.get("added").asInt()).isEqualTo(3);
        assertThat(result.get("duplicate").asInt()).isEqualTo(1);
        assertThat(result.get("invalid").asInt()).isEqualTo(1);
        assertThat(send(owner, post(LEADS + "/import", tenantId), upload, 200)
                .get("added").asInt()).isZero();

        assertThat(send(owner, get("/api/tenants/{id}/customers", tenantId), null, 200)
                .get("totalElements").asInt()).isEqualTo(3);
        JsonNode all = send(owner, get(LEADS, tenantId), null, 200).get("content");
        assertThat(all).hasSize(3);
        String leadId = null;
        for (JsonNode lead : all) {
            if ("+919876500001".equals(lead.get("phone").asText())) {
                leadId = lead.get("id").asText();
                assertThat(lead.get("customerId")).isEqualTo(existing.get("id"));
            }
        }

        send(owner, post(LEADS + "/assign", tenantId),
                "{\"leadIds\":[\"" + leadId + "\"],\"membershipId\":\"" + firstMember + "\"}", 204);
        assertThat(send(owner, get(LEADS + "?pool=true", tenantId), null, 200).get("content"))
                .hasSize(2);
        assertThat(send(first, get(LEADS, tenantId), null, 200).get("content")).hasSize(1);
        // Asking for more changes nothing for an employee.
        assertThat(send(second, get(LEADS + "?assignee=" + firstMember, tenantId), null, 200)
                .get("content")).isEmpty();
        send(first, post(LEADS + "/import", tenantId), upload, 403);
        send(first, post(LEADS + "/assign", tenantId), "{\"leadIds\":[\"" + leadId + "\"]}", 403);

        // Anyone can read the history from the customer.
        JsonNode history = send(second,
                get(LEADS + "/by-customer/{c}", tenantId, existing.get("id").asText()), null, 200);
        assertThat(history.get("lead").get("assignedTo").asText()).isEqualTo("lead-a");
        assertThat(history.get("history")).hasSize(2);
    }

    private UUID addStaff(UUID tenantId, AppUser user) {
        return transactionTemplate.execute(status -> {
            Tenant tenant = tenantRepository.findById(tenantId).orElseThrow();
            return membershipRepository.saveAndFlush(new TenantMembership(
                    tenant, user, TenantRole.STAFF, TenantMembershipStatus.ACTIVE)).getId();
        });
    }

    private JsonNode send(
            AppUser user,
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String body,
            int expectedStatus)
            throws Exception {
        request.with(authentication(localAuth(user, true))).with(csrf());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        String response = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return response.isEmpty() ? null : objectMapper.readTree(response);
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
