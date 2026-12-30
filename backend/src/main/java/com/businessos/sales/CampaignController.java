package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/campaigns")
public class CampaignController {

    private final CampaignService campaigns;

    public CampaignController(CampaignService campaigns) {
        this.campaigns = campaigns;
    }

    public record EntryRequest(
            @NotNull CampaignStatus status, BigDecimal spent, String results, String feedback) {}

    @GetMapping
    public List<CampaignViews.Row> all(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return campaigns.all(userId(principal), tenantId);
    }

    @GetMapping("/mine")
    public List<CampaignViews.Row> mine(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return campaigns.mine(userId(principal), tenantId);
    }

    @GetMapping("/{stepId}")
    public CampaignViews.Campaign view(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID stepId) {
        return campaigns.view(userId(principal), tenantId, stepId);
    }

    @PostMapping("/{stepId}/entries")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void record(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID stepId,
            @Valid @RequestBody EntryRequest request) {
        campaigns.record(
                userId(principal), tenantId, stepId, request.status(), request.spent(),
                request.results(), request.feedback());
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
