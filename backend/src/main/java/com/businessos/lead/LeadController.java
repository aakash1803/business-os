package com.businessos.lead;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.common.PageResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/leads")
public class LeadController {

    private final LeadService leadService;

    private final LeadProgressService progressService;

    private final LeadRevenueService revenueService;

    public LeadController(
            LeadService leadService,
            LeadProgressService progressService,
            LeadRevenueService revenueService) {
        this.revenueService = revenueService;
        this.progressService = progressService;
        this.leadService = leadService;
    }

    @GetMapping
    public PageResponse<LeadResponse> list(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID assignee,
            @RequestParam(defaultValue = "false") boolean pool,
            @RequestParam(defaultValue = "false") boolean review,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return PageResponse.from(
                leadService.list(
                        AuthenticatedUserPrincipal.requireUserId(principal),
                        tenantId, assignee, pool, review, search, page, size),
                lead -> lead);
    }

    @PostMapping("/import")
    public ImportLeadsResponse importNumbers(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody ImportLeadsRequest request) {
        return leadService.importNumbers(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, request.numbers());
    }

    @GetMapping("/assignees")
    public List<LeadAssignee> assignees(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return leadService.assignees(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PostMapping("/assign")
    public ResponseEntity<Void> assign(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody AssignLeadsRequest request) {
        leadService.assign(
                AuthenticatedUserPrincipal.requireUserId(principal),
                tenantId, request.leadIds(), request.membershipId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/today")
    public TodayResponse today(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return leadService.today(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PostMapping("/ad")
    public LeadResponse addAdLead(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody AddAdLeadRequest request) {
        return leadService.addAdLead(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, request.phone());
    }

    @PostMapping("/generate")
    public GenerateResponse generate(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return leadService.generate(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @GetMapping("/progress")
    public TeamProgressResponse teamProgress(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return progressService.team(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, date);
    }

    @GetMapping("/progress/{membershipId}")
    public EmployeeProgressResponse employeeProgress(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return progressService.employee(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, membershipId, date);
    }

    @GetMapping("/history")
    public EmployeeProgressResponse myHistory(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return progressService.mine(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, date);
    }

    @PostMapping("/{leadId}/payments")
    public LeadResponse recordPayment(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId,
            @Valid @RequestBody RecordPaymentRequest request) {
        return leadService.recordPayment(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, leadId, request);
    }

    @GetMapping("/revenue")
    public RevenueResponse revenue(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return revenueService.revenue(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, date);
    }

    @GetMapping("/limits")
    public LeadLimits limits(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return leadService.limits(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PutMapping("/limits")
    public LeadLimits updateLimits(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody LeadLimits request) {
        return leadService.updateLimits(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, request);
    }

    @GetMapping("/{leadId}")
    public LeadResponse get(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId) {
        return leadService.get(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, leadId);
    }

    @PostMapping("/{leadId}/calls")
    public LeadResponse recordCall(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId,
            @Valid @RequestBody RecordCallRequest request) {
        return leadService.recordCall(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, leadId, request);
    }

    @GetMapping("/by-customer/{customerId}")
    public LeadHistoryResponse historyForCustomer(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID customerId) {
        return leadService.historyForCustomer(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, customerId);
    }
    public record TextRequest(String text) {}

    @org.springframework.web.bind.annotation.PostMapping("/{leadId}/notes")
    @org.springframework.web.bind.annotation.ResponseStatus(
            org.springframework.http.HttpStatus.NO_CONTENT)
    public void addNote(
            @org.springframework.security.core.annotation.AuthenticationPrincipal
                    com.businessos.auth.AuthenticatedUserPrincipal principal,
            @org.springframework.web.bind.annotation.PathVariable java.util.UUID tenantId,
            @org.springframework.web.bind.annotation.PathVariable java.util.UUID leadId,
            @org.springframework.web.bind.annotation.RequestBody TextRequest request) {
        leadService.addNote(
                com.businessos.auth.AuthenticatedUserPrincipal.requireUserId(principal),
                tenantId, leadId, request.text());
    }

    @org.springframework.web.bind.annotation.PostMapping("/{leadId}/actions")
    @org.springframework.web.bind.annotation.ResponseStatus(
            org.springframework.http.HttpStatus.NO_CONTENT)
    public void logAction(
            @org.springframework.security.core.annotation.AuthenticationPrincipal
                    com.businessos.auth.AuthenticatedUserPrincipal principal,
            @org.springframework.web.bind.annotation.PathVariable java.util.UUID tenantId,
            @org.springframework.web.bind.annotation.PathVariable java.util.UUID leadId,
            @org.springframework.web.bind.annotation.RequestBody TextRequest request) {
        leadService.logAction(
                com.businessos.auth.AuthenticatedUserPrincipal.requireUserId(principal),
                tenantId, leadId, request.text());
    }

}
