package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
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
@RequestMapping("/api/tenants/{tenantId}/client-work")
public class ClientWorkController {

    private final ClientWorkService work;

    public ClientWorkController(ClientWorkService work) {
        this.work = work;
    }

    public record DetailsRequest(String businessDetails, String language) {}

    public record VersionRequest(String content, String fileName, Long fileSize) {}

    @GetMapping("/mine")
    public List<ClientWorkViews.Mine> mine(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return work.mine(userId(principal), tenantId);
    }

    @GetMapping("/leads/{leadId}")
    public ClientWorkViews.Work view(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId) {
        return work.view(userId(principal), tenantId, leadId);
    }

    @PostMapping("/leads/{leadId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void start(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId) {
        work.start(userId(principal), tenantId, leadId);
    }

    @PutMapping("/leads/{leadId}/details")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void describe(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId,
            @RequestBody DetailsRequest request) {
        work.describe(
                userId(principal), tenantId, leadId,
                request.businessDetails(), request.language());
    }

    @PostMapping("/steps/{stepId}/versions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addVersion(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID stepId,
            @RequestBody VersionRequest request) {
        work.addVersion(
                userId(principal), tenantId, stepId,
                request.content(), request.fileName(), request.fileSize());
    }

    @PostMapping("/steps/{stepId}/versions/{versionId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID stepId,
            @PathVariable UUID versionId) {
        work.approve(userId(principal), tenantId, stepId, versionId);
    }

    @PostMapping("/steps/{stepId}/done")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void done(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID stepId) {
        work.done(userId(principal), tenantId, stepId);
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
