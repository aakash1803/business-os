package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/tenants/{tenantId}/ai")
public class AiHistoryController {

    private final AiHistoryService history;

    public AiHistoryController(AiHistoryService history) {
        this.history = history;
    }

    public record ExchangeRequest(
            @NotNull UUID stepId, String provider, String text, List<AiMessage.Block> blocks,
            String reply, String sessionId) {}

    @GetMapping
    public List<AiHistoryService.Progress> progress(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return history.progress(userId(principal), tenantId);
    }

    @GetMapping("/{jobId}")
    public List<AiHistoryService.View> history(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId) {
        return history.history(userId(principal), tenantId, jobId);
    }

    @GetMapping("/{jobId}/sessions")
    public List<AiHistoryService.Session> sessions(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId) {
        return history.sessions(userId(principal), tenantId, jobId);
    }

    @PostMapping("/{jobId}/messages")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @Valid @RequestBody ExchangeRequest request) {
        history.add(userId(principal), tenantId, jobId, request.stepId(), request.provider(),
                request.text(), request.blocks(), request.reply(), request.sessionId());
    }

    @PutMapping("/{jobId}/messages/{messageId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @PathVariable UUID messageId) {
        history.approve(userId(principal), tenantId, jobId, messageId);
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
