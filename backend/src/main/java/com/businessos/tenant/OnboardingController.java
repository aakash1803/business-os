package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.ResponseEntity;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}")
public class OnboardingController {

    private final OnboardingService service;

    public OnboardingController(OnboardingService service) {
        this.service = service;
    }

    @GetMapping("/onboarding")
    public OnboardingStatusResponse status(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.status(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PostMapping("/onboarding")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveDetails(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CompleteOnboardingRequest request) {
        service.saveDetails(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, request);
    }

    @PostMapping(value = "/onboarding/aadhaar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void uploadAadhaar(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestPart("file") MultipartFile file) {
        service.uploadAadhaar(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, file);
    }

    @PostMapping("/onboarding/nda")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signNda(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody SignNdaRequest request,
            HttpServletRequest http) {
        service.signNda(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, request,
                http.getRemoteAddr());
    }

    @GetMapping("/nda/file")
    public ResponseEntity<byte[]> ndaFile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.ndaFile(AuthenticatedUserPrincipal.requireUserId(principal), tenantId)
                .toResponse();
    }

    @PostMapping(value = "/nda", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void uploadNda(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestPart("file") MultipartFile file) {
        service.uploadNda(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, file);
    }

    @GetMapping("/members/{membershipId}/documents")
    public MemberDocumentsResponse documents(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId) {
        return service.documents(
                AuthenticatedUserPrincipal.requireUserId(principal), tenantId, membershipId);
    }

    @GetMapping("/members/{membershipId}/aadhaar")
    public ResponseEntity<byte[]> aadhaarFile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID membershipId) {
        return service.aadhaarFile(
                        AuthenticatedUserPrincipal.requireUserId(principal), tenantId, membershipId)
                .toResponse();
    }
}
