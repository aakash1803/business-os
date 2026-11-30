package com.businessos.operating;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for weekly business operating schedules, date exceptions,
 * and timezone-aware effective schedule resolution.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/operating-schedule")
public class OperatingScheduleController {

    private final OperatingConfigurationService operatingConfigurationService;

    public OperatingScheduleController(
            OperatingConfigurationService operatingConfigurationService) {
        this.operatingConfigurationService = operatingConfigurationService;
    }

    @GetMapping
    public ResponseEntity<WeeklyOperatingScheduleResponse> getWeeklySchedule(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OperatingConfigurationService.WeeklyScheduleResult result =
                operatingConfigurationService.getWeeklySchedule(userId, tenantId);
        return ResponseEntity.ok(WeeklyOperatingScheduleResponse.from(result));
    }

    @PutMapping
    public ResponseEntity<WeeklyOperatingScheduleResponse> replaceWeeklySchedule(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody ReplaceWeeklyOperatingScheduleRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<OperatingConfigurationService.DayScheduleInput> days = request.days().stream()
                .map(OperatingDayScheduleRequest::toServiceInput)
                .toList();
        OperatingConfigurationService.WeeklyScheduleResult result =
                operatingConfigurationService.replaceWeeklySchedule(userId, tenantId, days);
        return ResponseEntity.ok(WeeklyOperatingScheduleResponse.from(result));
    }

    @GetMapping("/exceptions")
    public ResponseEntity<List<OperatingScheduleExceptionResponse>> listExceptions(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<OperatingScheduleExceptionResponse> responses = operatingConfigurationService
                .listExceptions(userId, tenantId, fromDate, toDate)
                .stream()
                .map(OperatingScheduleExceptionResponse::from)
                .toList();
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/exceptions/{exceptionId}")
    public ResponseEntity<OperatingScheduleExceptionResponse> getException(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID exceptionId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OperatingConfigurationService.ExceptionResult result =
                operatingConfigurationService.getException(userId, tenantId, exceptionId);
        return ResponseEntity.ok(OperatingScheduleExceptionResponse.from(result));
    }

    @PostMapping("/exceptions")
    public ResponseEntity<OperatingScheduleExceptionResponse> createException(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateOperatingScheduleExceptionRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OperatingConfigurationService.ExceptionResult created =
                operatingConfigurationService.createException(
                        userId, tenantId, request.toServiceInput());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(OperatingScheduleExceptionResponse.from(created));
    }

    @PutMapping("/exceptions/{exceptionId}")
    public ResponseEntity<OperatingScheduleExceptionResponse> updateException(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID exceptionId,
            @Valid @RequestBody UpdateOperatingScheduleExceptionRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OperatingConfigurationService.ExceptionResult updated =
                operatingConfigurationService.updateException(
                        userId, tenantId, exceptionId, request.toServiceInput());
        return ResponseEntity.ok(OperatingScheduleExceptionResponse.from(updated));
    }

    @DeleteMapping("/exceptions/{exceptionId}")
    public ResponseEntity<Void> deleteException(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID exceptionId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        operatingConfigurationService.deleteException(userId, tenantId, exceptionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/effective")
    public ResponseEntity<EffectiveOperatingScheduleResponse> getEffectiveSchedule(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) LocalDate date) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        OperatingConfigurationService.EffectiveScheduleResult resolved =
                operatingConfigurationService.resolveEffectiveSchedule(userId, tenantId, date);
        return ResponseEntity.ok(EffectiveOperatingScheduleResponse.from(resolved));
    }
}
