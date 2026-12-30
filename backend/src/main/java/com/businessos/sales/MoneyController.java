package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.task.IncentiveState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}")
public class MoneyController {

    private final MoneyService service;

    public MoneyController(MoneyService service) {
        this.service = service;
    }

    public record PayRequest(@NotNull UUID membershipId, @NotEmpty List<UUID> incentiveIds) {}

    public record DecisionRequest(@NotNull IncentiveState decision) {}

    @GetMapping("/incentives/mine")
    public MoneyViews.Mine mine(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.mine(userId(principal), tenantId);
    }

    @GetMapping("/incentives")
    public MoneyViews.Owed owed(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.owed(userId(principal), tenantId);
    }

    @PostMapping("/incentives/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId,
            @Valid @RequestBody DecisionRequest request) {
        service.decide(userId(principal), tenantId, taskId, request.decision());
    }

    @PostMapping("/incentives/payouts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void pay(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody PayRequest request) {
        service.pay(
                userId(principal), tenantId, request.membershipId(), request.incentiveIds());
    }

    @GetMapping("/profit")
    public MoneyViews.Profit profit(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate to) {
        return service.profit(userId(principal), tenantId, from, to);
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
