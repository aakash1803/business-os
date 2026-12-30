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

/** Upload, duplicate, assignment and access rules for leads, over HTTP against PostgreSQL. */
@SpringBootTest(properties = "app.leads.auto-distribution=true")
@AutoConfigureMockMvc
@ActiveProfiles("integration")
class LeadApiIntegrationTests {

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

        // Once asked not to be contacted, no further call can be recorded, by anyone.
        String calls = LEADS + "/{l}/calls";
        String stop = "{\"outcome\":\"CONNECTED\",\"statusId\":\"" + statusId(tenantId, "DO_NOT_CONTACT") + "\"}";
        send(first, post(calls, tenantId, leadId), stop, 200);
        send(first, post(calls, tenantId, leadId), stop, 409);
        send(owner, post(calls, tenantId, leadId), "{\"outcome\":\"WRONG_NUMBER\"}", 409);
    }

    @Test
    void leadsAreSharedAtCheckInFollowedUpAndMovedAtNoon() throws Exception {
        AppUser owner = saveCommittedUser("day-owner", "day-owner@businessos.io");
        AppUser a = saveCommittedUser("day-a", "day-a@businessos.io");
        AppUser b = saveCommittedUser("day-b", "day-b@businessos.io");
        UUID tenantId = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Day Co", BusinessType.OTHER))
                .tenantId();
        UUID memberA = addStaff(tenantId, a);
        UUID memberB = addStaff(tenantId, b);

        // Three a day for everyone, four for A.
        String limits = "{\"defaultLimit\":3,\"employees\":[{\"membershipId\":\"" + memberA
                + "\",\"limit\":4}]}";
        send(a, put(LEADS + "/limits", tenantId), limits, 403);
        send(owner, put(LEADS + "/limits", tenantId), limits, 200);
        StringBuilder numbers = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            numbers.append("987651000").append(i).append(' ').append(',');
        }
        send(owner, post(LEADS + "/import", tenantId), "{\"numbers\":\"" + numbers + "\"}", 200);

        String checkIn = "/api/tenants/{id}/attendance/check-in";
        send(a, post(checkIn, tenantId), null, 200);
        send(b, post(checkIn, tenantId), null, 200);
        JsonNode listA = send(a, get(LEADS + "/today", tenantId), null, 200);
        JsonNode listB = send(b, get(LEADS + "/today", tenantId), null, 200);
        assertThat(listA.get("total").asInt()).isEqualTo(4);
        assertThat(listB.get("total").asInt()).isEqualTo(3);

        LocalDate today = LocalDate.parse(listA.get("date").asText());
        LocalDate tomorrow = today.plusDays(1);
        String followUp = "{\"outcome\":\"CONNECTED\",\"statusId\":\"" + statusId(tenantId, "FOLLOW_UP") + "\",\"followUpDate\":\""
                + tomorrow + "\",\"note\":\"Call after lunch\"}";
        String first = leadId(listA, 0);
        String second = leadId(listA, 1);
        String third = leadId(listA, 2);
        send(a, post(LEADS + "/{l}/calls", tenantId, first), "{\"outcome\":\"CONNECTED\"}", 400);
        send(a, post(LEADS + "/{l}/calls", tenantId, first), followUp, 200);
        send(a, post(LEADS + "/{l}/calls", tenantId, second), "{\"outcome\":\"NO_ANSWER\"}", 200);
        send(a, post(LEADS + "/{l}/calls", tenantId, third), "{\"outcome\":\"WRONG_NUMBER\"}", 200);
        assertThat(send(a, get(LEADS + "/today", tenantId), null, 200).get("done").asInt())
                .isEqualTo(3);
        // Another employee cannot open or change it.
        send(b, get(LEADS + "/{l}", tenantId, first), null, 404);
        send(b, post(LEADS + "/{l}/calls", tenantId, first), followUp, 404);
        assertThat(send(owner, get("/api/tenants/{id}/customers?leadStatusId=" + statusId(tenantId, "INVALID"), tenantId), null, 200)
                .get("totalElements").asInt()).isEqualTo(1);

        String moving = leadId(listB, 0);
        send(b, post(LEADS + "/{l}/calls", tenantId, moving), followUp, 200);

        // Tomorrow A gets the two follow-ups, the unfinished call, then one new lead.
        dailyListService.buildList(tenantId, memberA, tomorrow);
        assertThat(kinds(tenantId, memberA, tomorrow))
                .containsExactlyInAnyOrder("FOLLOW_UP", "FOLLOW_UP", "CARRIED", "NEW");

        // B has not checked in by noon, so B's follow-up moves to A and a new lead goes back.
        jdbcTemplate.update(
                "INSERT INTO attendance (id, tenant_id, membership_id, work_date, check_in_at, "
                        + "created_at, created_by, updated_at, updated_by) "
                        + "VALUES (gen_random_uuid(), ?, ?, ?, now(), now(), ?, now(), ?)",
                tenantId, memberA, tomorrow, a.getId(), a.getId());
        dailyListService.runNoon(tenantId, tomorrow);
        dailyListService.runNoon(tenantId, tomorrow);
        assertThat(kinds(tenantId, memberA, tomorrow))
                .containsExactlyInAnyOrder("FOLLOW_UP", "FOLLOW_UP", "FOLLOW_UP", "CARRIED");
        assertThat(kinds(tenantId, memberB, tomorrow)).isEmpty();
        assertThat(send(a, get(LEADS + "/{l}", tenantId, moving), null, 200)
                .get("assignedMembershipId").asText()).isEqualTo(memberA.toString());

        // An ad lead is added on top, and cannot be claimed by someone else.
        String ad = "{\"phone\":\"98765 20000\"}";
        send(a, post(LEADS + "/ad", tenantId), ad, 200);
        send(a, post(LEADS + "/ad", tenantId), ad, 200);
        send(b, post(LEADS + "/ad", tenantId), ad, 409);
        assertThat(send(a, get(LEADS + "/today", tenantId), null, 200).get("total").asInt())
                // Three done today plus the ad lead; the unfinished one has moved to tomorrow.
                .isEqualTo(4);

        // Five unanswered calls hand the lead to the owner.
        JsonNode result = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            result = send(a, post(LEADS + "/{l}/calls", tenantId, second), "{\"outcome\":\"BUSY\"}", 200);
        }
        assertThat(result.get("needsReview").asBoolean()).isTrue();
        assertThat(send(owner, get(LEADS + "?review=true", tenantId), null, 200).get("content"))
                .hasSize(1);

        // Suspending B returns B's open leads to the pool.
        send(owner, patch("/api/tenants/{id}/members/{m}/status", tenantId, memberB),
                "{\"status\":\"SUSPENDED\"}", 200);
        assertThat(send(owner, get(LEADS + "?assignee=" + memberB, tenantId), null, 200)
                .get("content")).isEmpty();
    }

    private static String leadId(JsonNode today, int index) {
        return today.get("items").get(index).get("lead").get("id").asText();
    }

    private java.util.List<String> kinds(UUID tenantId, UUID membershipId, LocalDate date) {
        return jdbcTemplate.queryForList(
                "SELECT kind FROM lead_task WHERE tenant_id = ? AND membership_id = ? "
                        + "AND due_date = ? AND state <> 'MOVED'",
                String.class, tenantId, membershipId, date);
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
