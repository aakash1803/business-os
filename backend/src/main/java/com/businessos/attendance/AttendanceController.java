package com.businessos.attendance;

import com.businessos.auth.AuthenticatedUserPrincipal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @GetMapping
    public DailyAttendanceResponse getDay(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return attendanceService.getDay(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, date);
    }

    @GetMapping("/me")
    public MyAttendanceResponse getMine(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return attendanceService.getMine(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @GetMapping("/me/history")
    public AttendanceHistoryResponse getMyHistory(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return attendanceService.getMyHistory(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, month);
    }

    @PostMapping("/check-in")
    public MyAttendanceResponse checkIn(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return attendanceService.checkIn(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PostMapping("/check-out")
    public MyAttendanceResponse checkOut(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return attendanceService.checkOut(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }
}
