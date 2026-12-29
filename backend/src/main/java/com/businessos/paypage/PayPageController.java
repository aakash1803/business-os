package com.businessos.paypage;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tenants/{tenantId}/pay-page")
@Profile("!test")
public class PayPageController {

    private final PayPageService service;

    public PayPageController(PayPageService service) {
        this.service = service;
    }

    @GetMapping
    public PayPageSettings settings(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.settings(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addAccount(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody AccountRequest request) {
        service.saveAccount(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, null, request);
    }

    @PutMapping("/accounts/{accountId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editAccount(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID accountId,
            @Valid @RequestBody AccountRequest request) {
        service.saveAccount(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, accountId, request);
    }

    @DeleteMapping("/accounts/{accountId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID accountId) {
        service.deleteAccount(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, accountId);
    }

    @PostMapping("/plans")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addPlan(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody PlanRequest request) {
        service.savePlan(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, null, request);
    }

    @PutMapping("/plans/{planId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editPlan(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID planId,
            @Valid @RequestBody PlanRequest request) {
        service.savePlan(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, planId, request);
    }

    @DeleteMapping("/plans/{planId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePlan(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID planId) {
        service.deletePlan(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, planId);
    }

    @PutMapping("/employees/{membershipId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId,
            @Valid @RequestBody AssignAccountRequest request) {
        service.assign(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, membershipId, request.accountId());
    }

    @GetMapping("/my-link")
    public MyPayLink myLink(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.myLink(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }
}
