package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/training")
public class TrainingController {

    private final TrainingService service;

    public TrainingController(TrainingService service) {
        this.service = service;
    }

    public record ChangeItemRequest(String title, @NotNull Boolean required) {}

    public record MoveItemRequest(@NotNull Boolean up) {}

    @GetMapping("/items")
    public List<TrainingViews.RoleTraining> manage(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.manage(userId(principal), tenantId);
    }

    @PostMapping(value = "/items", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam UUID roleId,
            @RequestParam String title,
            @RequestParam(required = false) String url,
            @RequestParam boolean required,
            @RequestPart(value = "file", required = false) MultipartFile file) {
        service.add(userId(principal), tenantId, roleId, title, url, file, required);
    }

    @PutMapping("/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId,
            @jakarta.validation.Valid @RequestBody ChangeItemRequest request) {
        service.change(
                userId(principal), tenantId, itemId, request.title(), request.required());
    }

    @PostMapping("/items/{itemId}/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId,
            @jakarta.validation.Valid @RequestBody MoveItemRequest request) {
        service.move(userId(principal), tenantId, itemId, request.up());
    }

    @DeleteMapping("/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId) {
        service.remove(userId(principal), tenantId, itemId);
    }

    @GetMapping("/items/{itemId}/file")
    public ResponseEntity<byte[]> file(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId) {
        return service.file(userId(principal), tenantId, itemId).toResponse();
    }

    @GetMapping("/mine")
    public TrainingViews.Mine mine(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.mine(userId(principal), tenantId);
    }

    @PostMapping("/items/{itemId}/done")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markDone(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId) {
        service.markDone(userId(principal), tenantId, itemId);
    }

    @GetMapping("/progress")
    public List<TrainingViews.Person> team(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.team(userId(principal), tenantId);
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
