package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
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
@RequestMapping("/api/tenants/{tenantId}/prompts")
public class PromptTemplateController {

    private final PromptTemplateService prompts;

    public PromptTemplateController(PromptTemplateService prompts) {
        this.prompts = prompts;
    }

    public record PromptRequest(String name, PromptTemplate.Kind kind, String body) {}

    @GetMapping
    public List<PromptTemplateService.View> list(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return prompts.list(userId(principal), tenantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestBody PromptRequest request) {
        prompts.save(userId(principal), tenantId, null,
                request.name(), request.kind(), request.body());
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID id,
            @RequestBody PromptRequest request) {
        prompts.save(userId(principal), tenantId, id,
                request.name(), request.kind(), request.body());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID id) {
        prompts.delete(userId(principal), tenantId, id);
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
