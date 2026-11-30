package com.businessos.operating;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.businessos.tenant.UpdateTenantConfigurationRequest;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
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
 * Full-stack MockMvc API integration tests for M8 operating schedule endpoints backed by PostgreSQL 16.
 * Each test creates isolated users/tenants and deletes only its own rows in {@code finally}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("integration")
@EnabledIf("isPostgresReachable")
class OperatingScheduleApiIntegrationTests {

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
    void weeklyScheduleGetAndPutValidateDaysShiftsAndConsecutiveWindows() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("week");
            Authentication ownerAuth = localUserAuth(setup.ownerId());

            // Unconfigured initial GET -> 200 with 7 days and configured=false
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(ownerAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tenantId").value(setup.tenantA().toString()))
                    .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                    .andExpect(jsonPath("$.configured").value(false))
                    .andExpect(jsonPath("$.days", hasSize(7)));

            // Missing days (< 7) -> 400
            mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "days": [
                                        {
                                          "dayOfWeek": "MONDAY",
                                          "workingDay": true,
                                          "shifts": [{ "openTime": "09:00", "closeTime": "17:00" }]
                                        }
                                      ]
                                    }
                                    """))
                    .andExpect(status().isBadRequest());

            // Overlapping shifts -> 400
            String overlappingPayload = objectMapper.writeValueAsString(
                    new ReplaceWeeklyOperatingScheduleRequest(Arrays.stream(DayOfWeek.values())
                            .map(day -> day == DayOfWeek.MONDAY
                                    ? new OperatingDayScheduleRequest(
                                            day,
                                            true,
                                            List.of(
                                                    new OperatingShiftRequest(
                                                            "S1", LocalTime.of(9, 0), LocalTime.of(14, 0)),
                                                    new OperatingShiftRequest(
                                                            "S2", LocalTime.of(13, 0), LocalTime.of(18, 0))))
                                    : new OperatingDayScheduleRequest(day, false, List.of()))
                            .toList()));

            mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(overlappingPayload))
                    .andExpect(status().isBadRequest());

            // Valid full week with consecutive shifts on Monday and weekly holiday on Sunday -> 200
            String validWeekPayload = objectMapper.writeValueAsString(buildSampleWeekRequest());
            mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validWeekPayload))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.configured").value(true))
                    .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                    .andExpect(jsonPath("$.days", hasSize(7)))
                    .andExpect(jsonPath("$.days[0].dayOfWeek").value("MONDAY"))
                    .andExpect(jsonPath("$.days[0].workingDay").value(true))
                    .andExpect(jsonPath("$.days[0].shifts", hasSize(2)))
                    .andExpect(jsonPath("$.days[0].shifts[0].openTime").value("09:00:00"))
                    .andExpect(jsonPath("$.days[0].shifts[0].closeTime").value("13:00:00"))
                    .andExpect(jsonPath("$.days[0].shifts[1].openTime").value("13:00:00"))
                    .andExpect(jsonPath("$.days[6].dayOfWeek").value("SUNDAY"))
                    .andExpect(jsonPath("$.days[6].workingDay").value(false))
                    .andExpect(jsonPath("$.days[6].shifts", hasSize(0)));

            // Persisted GET verification
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(ownerAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.configured").value(true))
                    .andExpect(jsonPath("$.days[0].shifts", hasSize(2)));
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void exceptionCrudFilteringAndDuplicateDateConflict() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("exc");
            Authentication adminAuth = localUserAuth(setup.adminId());
            Authentication staffAuth = localUserAuth(setup.staffId());

            // Create CLOSED exception -> 201
            MvcResult closedRes = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "exceptionDate": "2026-12-25",
                                      "exceptionType": "CLOSED",
                                      "reason": "Christmas Day",
                                      "shifts": []
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.exceptionDate").value("2026-12-25"))
                    .andExpect(jsonPath("$.exceptionType").value("CLOSED"))
                    .andReturn();
            UUID closedId = extractId(closedRes);

            // Create MODIFIED_HOURS exception -> 201
            MvcResult modifiedRes = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "exceptionDate": "2026-12-31",
                                      "exceptionType": "MODIFIED_HOURS",
                                      "reason": "New Year Eve",
                                      "shifts": [
                                        { "label": "Early", "openTime": "10:00", "closeTime": "15:00" }
                                      ]
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.shifts", hasSize(1)))
                    .andReturn();
            UUID modifiedId = extractId(modifiedRes);

            // Duplicate exceptionDate -> 409 Conflict
            mockMvc.perform(post(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "exceptionDate": "2026-12-25",
                                      "exceptionType": "CLOSED"
                                    }
                                    """))
                    .andExpect(status().isConflict());

            // Invalid CLOSED with shifts -> 400
            mockMvc.perform(post(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "exceptionDate": "2026-12-26",
                                      "exceptionType": "CLOSED",
                                      "shifts": [{ "openTime": "09:00", "closeTime": "12:00" }]
                                    }
                                    """))
                    .andExpect(status().isBadRequest());

            // List with date-range filter -> 200
            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("fromDate", "2026-12-24")
                            .param("toDate", "2026-12-26"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(closedId.toString()));

            // Invalid date range fromDate > toDate -> 400
            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("fromDate", "2026-12-31")
                            .param("toDate", "2026-12-01"))
                    .andExpect(status().isBadRequest());

            // Get by ID -> 200
            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantA(),
                            modifiedId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reason").value("New Year Eve"));

            // Update -> 200
            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantA(),
                            modifiedId)
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "exceptionDate": "2026-12-31",
                                      "exceptionType": "MODIFIED_HOURS",
                                      "reason": "Extended NYE",
                                      "shifts": [
                                        { "label": "Morning", "openTime": "09:00", "closeTime": "13:00" },
                                        { "label": "Evening", "openTime": "16:00", "closeTime": "20:00" }
                                      ]
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reason").value("Extended NYE"))
                    .andExpect(jsonPath("$.shifts", hasSize(2)));

            // Delete -> 204, subsequent GET -> 404
            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantA(),
                            closedId)
                            .with(authentication(adminAuth))
                            .with(csrf()))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantA(),
                            closedId)
                            .with(authentication(staffAuth)))
                    .andExpect(status().isNotFound());
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void effectiveScheduleEndpointResolvesPriorityAndValidatesDateParam() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("eff");
            Authentication ownerAuth = localUserAuth(setup.ownerId());
            Authentication staffAuth = localUserAuth(setup.staffId());

            // Unconfigured -> UNCONFIGURED (2026-11-30 is Monday)
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("date", "2026-11-30"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.open").value(false))
                    .andExpect(jsonPath("$.source").value("UNCONFIGURED"))
                    .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"));

            // Configure weekly schedule
            mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(buildSampleWeekRequest())))
                    .andExpect(status().isOk());

            // Add CLOSED on Monday 2026-12-07 & MODIFIED_HOURS on Sunday 2026-12-13
            mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", setup.tenantA())
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exceptionDate\":\"2026-12-07\",\"exceptionType\":\"CLOSED\",\"reason\":\"Closed Mon\"}"))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", setup.tenantA())
                            .with(authentication(ownerAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "exceptionDate": "2026-12-13",
                                      "exceptionType": "MODIFIED_HOURS",
                                      "reason": "Sunday Special",
                                      "shifts": [{ "openTime": "10:00", "closeTime": "14:00" }]
                                    }
                                    """))
                    .andExpect(status().isCreated());

            // Regular working Monday -> WEEKLY_SCHEDULE
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("date", "2026-11-30"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.open").value(true))
                    .andExpect(jsonPath("$.source").value("WEEKLY_SCHEDULE"))
                    .andExpect(jsonPath("$.shifts", hasSize(2)));

            // Regular holiday Sunday -> WEEKLY_HOLIDAY
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("date", "2026-12-06"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.open").value(false))
                    .andExpect(jsonPath("$.source").value("WEEKLY_HOLIDAY"));

            // Exception CLOSED -> EXCEPTION_CLOSED
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("date", "2026-12-07"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.open").value(false))
                    .andExpect(jsonPath("$.source").value("EXCEPTION_CLOSED"))
                    .andExpect(jsonPath("$.reason").value("Closed Mon"));

            // Exception MODIFIED_HOURS -> EXCEPTION_MODIFIED
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("date", "2026-12-13"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.open").value(true))
                    .andExpect(jsonPath("$.source").value("EXCEPTION_MODIFIED"))
                    .andExpect(jsonPath("$.shifts", hasSize(1)));

            // Missing or malformed date -> 400
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth)))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", setup.tenantA())
                            .with(authentication(staffAuth))
                            .param("date", "invalid"))
                    .andExpect(status().isBadRequest());
        } finally {
            cleanupTestSetup(setup);
        }
    }

    @Test
    void roleAuthorizationCsrfAndCrossTenantIsolationEnforce401_403And404() throws Exception {
        TestSetup setup = null;
        try {
            setup = createTestSetup("auth");
            Authentication adminAuth = localUserAuth(setup.adminId());
            Authentication managerAuth = localUserAuth(setup.managerId());
            Authentication staffAuth = localUserAuth(setup.staffId());
            Authentication outsiderAuth = localUserAuth(setup.outsiderId());

            MvcResult exceptionRes = mockMvc.perform(post(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions",
                            setup.tenantA())
                            .with(authentication(adminAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"CLOSED\"}"))
                    .andExpect(status().isCreated())
                    .andReturn();
            UUID exceptionA = extractId(exceptionRes);

            // Unauthenticated -> 401
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", setup.tenantA()))
                    .andExpect(status().isUnauthorized());

            // Missing CSRF -> 403
            mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", setup.tenantA())
                            .with(authentication(adminAuth))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exceptionDate\":\"2026-12-26\",\"exceptionType\":\"CLOSED\"}"))
                    .andExpect(status().isForbidden());

            // MANAGER and STAFF can read, but get 403 for all writes
            String weekBody = objectMapper.writeValueAsString(buildSampleWeekRequest());
            for (Authentication readOnlyAuth : List.of(managerAuth, staffAuth)) {
                mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                                .with(authentication(readOnlyAuth)))
                        .andExpect(status().isOk());

                mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                                .with(authentication(readOnlyAuth))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(weekBody))
                        .andExpect(status().isForbidden());

                mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", setup.tenantA())
                                .with(authentication(readOnlyAuth))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"exceptionDate\":\"2026-12-26\",\"exceptionType\":\"CLOSED\"}"))
                        .andExpect(status().isForbidden());

                mockMvc.perform(put(
                                "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                                setup.tenantA(),
                                exceptionA)
                                .with(authentication(readOnlyAuth))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"CLOSED\"}"))
                        .andExpect(status().isForbidden());

                mockMvc.perform(delete(
                                "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                                setup.tenantA(),
                                exceptionA)
                                .with(authentication(readOnlyAuth))
                                .with(csrf()))
                        .andExpect(status().isForbidden());
            }

            // Non-member accessing tenantA -> 403
            mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", setup.tenantA())
                            .with(authentication(outsiderAuth)))
                    .andExpect(status().isForbidden());

            // Cross-tenant exceptionId under tenantB -> 404
            mockMvc.perform(get(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantB(),
                            exceptionA)
                            .with(authentication(outsiderAuth)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(put(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantB(),
                            exceptionA)
                            .with(authentication(outsiderAuth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"CLOSED\"}"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete(
                            "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                            setup.tenantB(),
                            exceptionA)
                            .with(authentication(outsiderAuth))
                            .with(csrf()))
                    .andExpect(status().isNotFound());
        } finally {
            cleanupTestSetup(setup);
        }
    }

    private static ReplaceWeeklyOperatingScheduleRequest buildSampleWeekRequest() {
        List<OperatingDayScheduleRequest> days = Arrays.stream(DayOfWeek.values())
                .map(day -> day == DayOfWeek.SUNDAY
                        ? new OperatingDayScheduleRequest(day, false, List.of())
                        : new OperatingDayScheduleRequest(
                                day,
                                true,
                                List.of(
                                        new OperatingShiftRequest(
                                                "Morning", LocalTime.of(9, 0), LocalTime.of(13, 0)),
                                        new OperatingShiftRequest(
                                                "Afternoon", LocalTime.of(13, 0), LocalTime.of(17, 0)))))
                .toList();
        return new ReplaceWeeklyOperatingScheduleRequest(days);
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
                    owner.getId(), new CreateTenantRequest("Op A " + prefix, BusinessType.SALON)).tenantId();
            tenantService.updateTenantConfiguration(
                    owner.getId(),
                    tenantA,
                    new UpdateTenantConfigurationRequest("en-IN", "Asia/Kolkata"));
            UUID tenantB = tenantService.createTenant(
                    outsider.getId(), new CreateTenantRequest("Op B " + prefix, BusinessType.SALON)).tenantId();

            var tenantEntityA = tenantRepository.findById(tenantA).orElseThrow();
            tenantMembershipRepository.saveAndFlush(new TenantMembership(
                    tenantEntityA, admin, TenantRole.ADMIN, TenantMembershipStatus.ACTIVE));
            tenantMembershipRepository.saveAndFlush(new TenantMembership(
                    tenantEntityA, manager, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE));
            tenantMembershipRepository.saveAndFlush(new TenantMembership(
                    tenantEntityA, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));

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
                entityManager.createNativeQuery(
                                "DELETE FROM operating_exception_shift WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM operating_schedule_exception WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM operating_shift WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery(
                                "DELETE FROM operating_day_schedule WHERE tenant_id = :tenantId")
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
