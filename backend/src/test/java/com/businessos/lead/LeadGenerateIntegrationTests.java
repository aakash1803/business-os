package com.businessos.lead;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** With automatic sharing off, lists appear only when the owner presses Generate. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class LeadGenerateIntegrationTests {

    private static final String LEADS = "/api/tenants/{id}/leads";

    @Autowired private LeadStatusRepository statusRepository;
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private DailyListService dailyListService;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Test
    void leadsAreSharedOnlyWhenTheOwnerGenerates() throws Exception {
        AppUser owner = saveCommittedUser("gen-owner", "gen-owner@businessos.io");
        AppUser a = saveCommittedUser("gen-a", "gen-a@businessos.io");
        AppUser b = saveCommittedUser("gen-b", "gen-b@businessos.io");
        UUID tenantId = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Gen Co", BusinessType.OTHER))
                .tenantId();
        addStaff(tenantId, a);
        addStaff(tenantId, b);
        send(owner, put(LEADS + "/limits", tenantId), "{\"defaultLimit\":3,\"employees\":[]}", 200);
        send(owner, post(LEADS + "/import", tenantId),
                "{\"numbers\":\"9876520000,9876520001,9876520002,9876520003,9876520004\"}", 200);
        send(owner, post(LEADS + "/generate", tenantId), null, 409);

        send(a, post("/api/tenants/{id}/attendance/check-in", tenantId), null, 200);
        assertThat(send(a, get(LEADS + "/today", tenantId), null, 200).get("total").asInt()).isZero();
        send(a, post(LEADS + "/generate", tenantId), null, 403);
        JsonNode result = send(owner, post(LEADS + "/generate", tenantId), null, 200);
        assertThat(result.get("employees")).hasSize(1);
        assertThat(result.get("unassigned").asInt()).isEqualTo(2);

        // Pressing again serves whoever has arrived since, without repeating anyone's leads.
        send(b, post("/api/tenants/{id}/attendance/check-in", tenantId), null, 200);
        assertThat(send(owner, post(LEADS + "/generate", tenantId), null, 200)
                .get("unassigned").asInt()).isZero();
        assertThat(send(a, get(LEADS + "/today", tenantId), null, 200).get("total").asInt())
                .isEqualTo(3);
        assertThat(send(b, get(LEADS + "/today", tenantId), null, 200).get("total").asInt())
                .isEqualTo(2);

        // The owner sees what each employee did with their list.
        JsonNode listA = send(a, get(LEADS + "/today", tenantId), null, 200);
        String first = listA.get("items").get(0).get("lead").get("id").asText();
        String second = listA.get("items").get(1).get("lead").get("id").asText();
        send(a, post(LEADS + "/{l}/calls", tenantId, first),
                "{\"outcome\":\"CONNECTED\",\"statusId\":\"" + statusId(tenantId, "CONVERTED") + "\",\"note\":\"Bought\"}", 200);
        send(a, post(LEADS + "/{l}/calls", tenantId, second), "{\"outcome\":\"NO_ANSWER\"}", 200);
        send(a, get(LEADS + "/progress", tenantId), null, 403);
        send(owner, get(LEADS + "/progress?date=2999-01-01", tenantId), null, 400);

        JsonNode rowA = null;
        for (JsonNode row : send(owner, get(LEADS + "/progress", tenantId), null, 200).get("employees")) {
            if ("gen-a".equals(row.get("name").asText())) {
                rowA = row;
            }
        }
        assertThat(rowA.get("assigned").asInt()).isEqualTo(3);
        assertThat(rowA.get("done").asInt()).isEqualTo(2);
        assertThat(rowA.get("pending").asInt()).isEqualTo(1);
        assertThat(rowA.get("converted").asInt()).isEqualTo(1);
        assertThat(rowA.get("calls").asInt()).isEqualTo(2);
        assertThat(rowA.get("outcomes").get("NO_ANSWER").asInt()).isEqualTo(1);
        assertThat(rowA.get("checkInAt").isNull()).isFalse();

        String memberPath = LEADS + "/progress/" + rowA.get("membershipId").asText();
        JsonNode detail = send(owner, get(memberPath, tenantId), null, 200);
        assertThat(detail.get("items")).hasSize(3);
        assertThat(detail.get("items").toString()).contains("Bought");
        send(a, get(memberPath, tenantId), null, 403);

        // A payment converts the lead, counts once and shows in the owner's revenue only.
        String third = listA.get("items").get(2).get("lead").get("id").asText();
        send(a, post(LEADS + "/{l}/calls", tenantId, third),
                "{\"outcome\":\"CONNECTED\",\"statusId\":\"" + statusId(tenantId, "READY_FOR_PAYMENT") + "\",\"followUpDate\":\""
                        + java.time.LocalDate.now().plusDays(3) + "\"}", 200);
        send(a, post(LEADS + "/{l}/payments", tenantId, third), "{\"amount\":0}", 400);
        send(b, post(LEADS + "/{l}/payments", tenantId, third), "{\"amount\":10}", 404);
        assertThat(send(a, post(LEADS + "/{l}/payments", tenantId, third), "{\"amount\":1500.50,\"reference\":\"UPI-1\"}", 200)
                .get("status").get("name").asText()).isEqualTo("Converted");
        send(a, post(LEADS + "/{l}/payments", tenantId, third), "{\"amount\":1500.50,\"reference\":\"UPI-1\"}", 409);
        send(a, get(LEADS + "/revenue", tenantId), null, 403);
        // Nothing counts until the owner confirms it.
        assertThat(send(owner, get(LEADS + "/revenue", tenantId), null, 200)
                .get("day").get("total").asDouble()).isZero();
        UUID paymentId = java.util.UUID.fromString(
                send(owner, get("/api/tenants/{id}/sales/payments", tenantId), null, 200)
                        .get("waiting").get(0).get("id").asText());
        // Only the owner or the employee with the lead may confirm it.
        send(b, post("/api/tenants/{id}/sales/payments/{p}/confirm", tenantId, paymentId), null, 404);
        send(owner, post("/api/tenants/{id}/sales/payments/{p}/confirm", tenantId, paymentId),
                null, 204);
        JsonNode revenue = send(owner, get(LEADS + "/revenue", tenantId), null, 200);
        for (String period : new String[] {"day", "week", "month", "year"}) {
            assertThat(revenue.get(period).get("total").asDouble()).isEqualTo(1500.50);
        }
        assertThat(revenue.get("payments")).hasSize(1);
        assertThat(revenue.get("year").get("points")).hasSize(12);

        // Employees see their own days, and only theirs.
        assertThat(send(a, get(LEADS + "/history", tenantId), null, 200).get("items")).hasSize(3);
        assertThat(send(b, get(LEADS + "/history", tenantId), null, 200).get("items")).hasSize(2);
        assertThat(send(a, get(LEADS + "/history?date=2020-01-01", tenantId), null, 200).get("items"))
                .isEmpty();
    }

    /** The ID of a seeded status, found by the name it starts with. */
    private UUID statusId(UUID tenantId, String key) {
        String name = key.equals("FOLLOW_UP")
                ? "Follow-up"
                : key.charAt(0) + key.substring(1).toLowerCase().replace('_', ' ');
        return statusRepository.findAllByTenantIdOrderByPosition(tenantId).stream()
                .filter(status -> status.getName().equals(name))
                .findFirst()
                .orElseThrow()
                .getId();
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
