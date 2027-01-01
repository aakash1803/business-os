package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.files.FileContent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/work")
public class WorkController {

    private final WorkService work;

    public WorkController(WorkService work) {
        this.work = work;
    }

    public record GenerateRequest(
            UUID planId, @NotNull List<UUID> serviceIds, BigDecimal amount, String details) {}

    public record ManualRequest(
            String phone, UUID planId, @NotNull List<UUID> serviceIds, BigDecimal amount,
            String details) {}

    public record DetailsRequest(String details) {}

    public record StatusRequest(@NotNull JobStatus status) {}

    /** A null membership leaves the card unassigned. */
    public record AssigneeRequest(UUID membershipId) {}

    public record DoneRequest(boolean done) {}

    public record PayRequest(BigDecimal amount, String reference) {}

    public record Generated(UUID id) {}

    @GetMapping
    public WorkViews.Board board(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return work.board(userId(principal), tenantId);
    }

    @GetMapping("/options")
    public WorkViews.Options options(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return work.options(userId(principal), tenantId);
    }

    @GetMapping("/{jobId}")
    public WorkViews.Detail detail(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId) {
        return work.detail(userId(principal), tenantId, jobId);
    }

    @PostMapping("/leads/{leadId}")
    public Generated generate(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID leadId,
            @Valid @RequestBody GenerateRequest request) {
        return new Generated(work.generate(
                userId(principal), tenantId, leadId,
                request.planId(), request.serviceIds(), request.amount(), request.details()));
    }

    @PostMapping("/manual")
    public Generated add(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody ManualRequest request) {
        return new Generated(work.generateForPhone(
                userId(principal), tenantId, request.phone(),
                request.planId(), request.serviceIds(), request.amount(), request.details()));
    }

    @PutMapping("/{jobId}/details")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void details(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @RequestBody DetailsRequest request) {
        work.saveDetails(userId(principal), tenantId, jobId, request.details());
    }

    @PostMapping("/{jobId}/images")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addImage(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @RequestParam("file") MultipartFile file) {
        work.addImage(userId(principal), tenantId, jobId, file);
    }

    @GetMapping("/{jobId}/images/{name}")
    public ResponseEntity<byte[]> image(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @PathVariable String name) {
        FileContent image = work.image(userId(principal), tenantId, jobId, name);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .body(image.content());
    }

    @DeleteMapping("/{jobId}/images/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeImage(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @PathVariable String name) {
        work.removeImage(userId(principal), tenantId, jobId, name);
    }

    @PutMapping("/{jobId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @Valid @RequestBody StatusRequest request) {
        work.move(userId(principal), tenantId, jobId, request.status());
    }

    @PutMapping("/{jobId}/assignee")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @RequestBody AssigneeRequest request) {
        work.assign(userId(principal), tenantId, jobId, request.membershipId());
    }

    @PutMapping("/{jobId}/services/{stepId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @PathVariable UUID stepId,
            @RequestBody DoneRequest request) {
        work.setDone(userId(principal), tenantId, jobId, stepId, request.done());
    }

    @PostMapping("/{jobId}/payment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void pay(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @RequestBody PayRequest request) {
        work.pay(userId(principal), tenantId, jobId, request.amount(), request.reference());
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
