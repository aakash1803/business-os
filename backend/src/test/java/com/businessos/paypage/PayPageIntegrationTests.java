package com.businessos.paypage;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import java.time.LocalDate;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Payment accounts, plans and employee links, over HTTP against PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class PayPageIntegrationTests {

    private static final String LEADS = "/api/tenants/{id}/leads";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Test
    void customersPayIntoTheAccountTheOwnerChose() throws Exception {
        AppUser owner = saveCommittedUser("pay-owner", "pay-owner@businessos.io");
        AppUser staff = saveCommittedUser("pay-staff", "pay-staff@businessos.io");
        UUID tenantId = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Pay Co", BusinessType.OTHER))
                .tenantId();
        UUID membershipId = addStaff(tenantId, staff);
        String base = "/api/tenants/{t}/pay-page";

        send(staff, get(base, tenantId), null, 403);
        send(staff, post(base + "/accounts", tenantId),
                "{\"label\":\"X\",\"payeeName\":\"X\",\"upiId\":\"thief@upi\"}", 403);
        send(owner, post(base + "/accounts", tenantId),
                "{\"label\":\"A\",\"payeeName\":\"Pay Co\",\"upiId\":\"not-an-id\"}", 400);
        send(owner, post(base + "/accounts", tenantId),
                "{\"label\":\"A\",\"payeeName\":\"Pay Co\",\"upiId\":\"payco@okaxis\"}", 204);
        send(owner, post(base + "/plans", tenantId),
                "{\"amount\":3000,\"features\":[\"Daily delivery\",\" \"]}", 204);
        assertThat(send(staff, get(base + "/my-link", tenantId), null, 200).get("token").isNull())
                .isTrue();

        String accountId =
                send(owner, get(base, tenantId), null, 200).get("accounts").get(0).get("id").asText();
        send(owner, put(base + "/employees/{m}", tenantId, membershipId),
                "{\"accountId\":\"" + accountId + "\"}", 204);
        send(owner, delete(base + "/accounts/{a}", tenantId, accountId), null, 409);
        String token =
                send(staff, get(base + "/my-link", tenantId), null, 200).get("token").asText();

        // No sign-in needed, and the account comes from the server, not the link.
        String body = mockMvc.perform(get("/api/public/pay/{t}", token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("payco@okaxis", "Daily delivery", "3000");
        mockMvc.perform(get("/api/public/pay/{t}", "guessed")).andExpect(status().isNotFound());
        assertThat(send(owner, get(base, tenantId), null, 200).get("changes")).hasSize(2);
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
