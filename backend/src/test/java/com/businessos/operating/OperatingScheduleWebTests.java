package com.businessos.operating;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.businessos.operating.OperatingConfigurationService.DayScheduleResult;
import com.businessos.operating.OperatingConfigurationService.EffectiveResolutionSource;
import com.businessos.operating.OperatingConfigurationService.EffectiveScheduleResult;
import com.businessos.operating.OperatingConfigurationService.ExceptionInput;
import com.businessos.operating.OperatingConfigurationService.ExceptionResult;
import com.businessos.operating.OperatingConfigurationService.ShiftResult;
import com.businessos.operating.OperatingConfigurationService.WeeklyScheduleResult;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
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
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OperatingScheduleController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("webtest")
@TestPropertySource(properties = {
    "app.auth.frontend-origin=http://localhost:5173",
    "app.auth.frontend-url=http://localhost:5173/",
    "app.auth.cognito-domain=https://test.auth.ap-south-1.amazoncognito.com",
    "app.auth.logout-redirect-uri=http://localhost:5173/",
    "app.auth.cookie-secure=false"
})
class OperatingScheduleWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OperatingConfigurationService operatingConfigurationService;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void unauthenticatedAndNonLocalPrincipalsReceive401() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID exceptionId = UUID.randomUUID();

        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", tenantId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":[]}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/exceptions", tenantId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(
                        "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                        tenantId,
                        exceptionId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", tenantId)
                        .param("date", "2026-12-01"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", tenantId).with(oidcLogin()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(operatingConfigurationService);
    }

    @Test
    void unsafeMethodsWithoutCsrfTokenReceive403() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID exceptionId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":[]}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", tenantId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"CLOSED\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(
                        "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                        tenantId,
                        exceptionId)
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"CLOSED\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(
                        "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                        tenantId,
                        exceptionId)
                        .with(authentication(auth)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(operatingConfigurationService);
    }

    @Test
    void invalidRequestBodiesAndQueryParamsReturn400() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID exceptionId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        // Empty days list -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":[]}"))
                .andExpect(status().isBadRequest());

        // Missing workingDay / openTime -> 400
        mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "days": [
                                    { "dayOfWeek": "MONDAY", "shifts": [{ "closeTime": "17:00" }] }
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest());

        // Invalid exceptionType / missing exceptionDate -> 400
        mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exceptionType\":\"CLOSED\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(
                        "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                        tenantId,
                        exceptionId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"INVALID\"}"))
                .andExpect(status().isBadRequest());

        // Malformed query date / UUID -> 400
        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", tenantId)
                        .with(authentication(auth))
                        .param("date", "not-a-date"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/exceptions", tenantId)
                        .with(authentication(auth))
                        .param("fromDate", "2026-99-99"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(operatingConfigurationService);
    }

    @Test
    void endpointsMapResponsesAndForwardPathTenantIdWithoutBodySpoofing() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID pathTenantId = UUID.randomUUID();
        UUID exceptionId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        ShiftResult shift = new ShiftResult(
                UUID.randomUUID(), 0, "Main", LocalTime.of(9, 0), LocalTime.of(17, 0));
        WeeklyScheduleResult week = new WeeklyScheduleResult(
                pathTenantId,
                "Asia/Kolkata",
                true,
                List.of(new DayScheduleResult(DayOfWeek.MONDAY, true, List.of(shift))));
        ExceptionResult exception = new ExceptionResult(
                exceptionId,
                pathTenantId,
                LocalDate.of(2026, 12, 25),
                OperatingExceptionType.MODIFIED_HOURS,
                "Holiday Hours",
                List.of(shift),
                Instant.now(),
                Instant.now());
        EffectiveScheduleResult effective = new EffectiveScheduleResult(
                pathTenantId,
                LocalDate.of(2026, 12, 25),
                DayOfWeek.FRIDAY,
                "Asia/Kolkata",
                true,
                EffectiveResolutionSource.EXCEPTION_MODIFIED,
                "Holiday Hours",
                List.of(shift));

        when(operatingConfigurationService.getWeeklySchedule(userId, pathTenantId))
                .thenReturn(week);
        when(operatingConfigurationService.replaceWeeklySchedule(eq(userId), eq(pathTenantId), anyList()))
                .thenReturn(week);
        when(operatingConfigurationService.createException(
                eq(userId), eq(pathTenantId), any(ExceptionInput.class)))
                .thenReturn(exception);
        when(operatingConfigurationService.resolveEffectiveSchedule(
                userId, pathTenantId, LocalDate.of(2026, 12, 25)))
                .thenReturn(effective);

        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule", pathTenantId)
                        .with(authentication(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(pathTenantId.toString()))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.days[0].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.days[0].shifts[0].openTime").value("09:00:00"));

        mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", pathTenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "%s",
                                  "days": [
                                    {
                                      "dayOfWeek": "MONDAY",
                                      "workingDay": true,
                                      "shifts": [
                                        { "label": "Main", "openTime": "09:00", "closeTime": "17:00" }
                                      ]
                                    }
                                  ]
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(pathTenantId.toString()));

        mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", pathTenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "%s",
                                  "exceptionDate": "2026-12-25",
                                  "exceptionType": "MODIFIED_HOURS",
                                  "reason": "Holiday Hours",
                                  "shifts": [
                                    { "label": "Main", "openTime": "09:00", "closeTime": "17:00" }
                                  ]
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(exceptionId.toString()))
                .andExpect(jsonPath("$.tenantId").value(pathTenantId.toString()))
                .andExpect(jsonPath("$.exceptionType").value("MODIFIED_HOURS"));

        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", pathTenantId)
                        .with(authentication(auth))
                        .param("date", "2026-12-25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.source").value("EXCEPTION_MODIFIED"))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"));

        mockMvc.perform(delete(
                        "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                        pathTenantId,
                        exceptionId)
                        .with(authentication(auth))
                        .with(csrf()))
                .andExpect(status().isNoContent());

        verify(operatingConfigurationService).deleteException(userId, pathTenantId, exceptionId);
    }

    @Test
    void serviceExceptionsMapTo400_403_404And409() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID exceptionId = UUID.randomUUID();
        Authentication auth = localUserAuth(userId);

        when(operatingConfigurationService.resolveEffectiveSchedule(userId, tenantId, null))
                .thenThrow(new BadRequestException("Date is required"));
        when(operatingConfigurationService.replaceWeeklySchedule(eq(userId), eq(tenantId), anyList()))
                .thenThrow(new AccessDeniedException("Role not allowed"));
        when(operatingConfigurationService.getException(userId, tenantId, exceptionId))
                .thenThrow(new ResourceNotFoundException("Operating schedule exception not found"));
        when(operatingConfigurationService.createException(
                eq(userId), eq(tenantId), any(ExceptionInput.class)))
                .thenThrow(new ConflictException("Duplicate exception date"));

        mockMvc.perform(get("/api/tenants/{tenantId}/operating-schedule/effective", tenantId)
                        .with(authentication(auth)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Date is required"));

        mockMvc.perform(put("/api/tenants/{tenantId}/operating-schedule", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "days": [
                                    { "dayOfWeek": "MONDAY", "workingDay": false, "shifts": [] }
                                  ]
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(
                        "/api/tenants/{tenantId}/operating-schedule/exceptions/{exceptionId}",
                        tenantId,
                        exceptionId)
                        .with(authentication(auth)))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/tenants/{tenantId}/operating-schedule/exceptions", tenantId)
                        .with(authentication(auth))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exceptionDate\":\"2026-12-25\",\"exceptionType\":\"CLOSED\"}"))
                .andExpect(status().isConflict());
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
