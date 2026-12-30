package com.businessos.lead;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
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
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/lead-statuses")
public class LeadStatusController {

    private final LeadStatusService service;

    public LeadStatusController(LeadStatusService service) {
        this.service = service;
    }

    public record AddStatusRequest(
            String name, @NotNull StatusCategory category, @NotNull Boolean takesPayment) {}

    public record ChangeStatusRequest(String name, @NotNull Boolean takesPayment) {}

    public record MoveStatusRequest(@NotNull Boolean up) {}

    @GetMapping
    public List<LeadStatusView> list(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.list(userId(principal), tenantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody AddStatusRequest request) {
        service.add(
                userId(principal), tenantId,
                request.name(), request.category(), request.takesPayment());
    }

    @PutMapping("/{statusId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID statusId,
            @Valid @RequestBody ChangeStatusRequest request) {
        service.change(
                userId(principal), tenantId, statusId, request.name(), request.takesPayment());
    }

    @PostMapping("/{statusId}/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID statusId,
            @Valid @RequestBody MoveStatusRequest request) {
        service.move(userId(principal), tenantId, statusId, request.up());
    }

    @DeleteMapping("/{statusId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID statusId) {
        service.remove(userId(principal), tenantId, statusId);
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
