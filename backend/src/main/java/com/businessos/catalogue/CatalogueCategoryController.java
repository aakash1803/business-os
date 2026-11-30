package com.businessos.catalogue;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped REST endpoints for managing catalogue categories.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/catalogue/categories")
public class CatalogueCategoryController {

    private final CatalogueService catalogueService;

    public CatalogueCategoryController(CatalogueService catalogueService) {
        this.catalogueService = catalogueService;
    }

    @GetMapping
    public ResponseEntity<List<CatalogueCategoryResponse>> listCategories(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) CatalogueCategoryStatus status) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        List<CatalogueCategoryResponse> response = catalogueService
                .listCategories(userId, tenantId, status)
                .stream()
                .map(CatalogueCategoryResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<CatalogueCategoryResponse> createCategory(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateCatalogueCategoryRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueCategory created = catalogueService.createCategory(
                userId, tenantId, request.name(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CatalogueCategoryResponse.from(created));
    }

    @PutMapping("/{categoryId}")
    public ResponseEntity<CatalogueCategoryResponse> updateCategory(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID categoryId,
            @Valid @RequestBody UpdateCatalogueCategoryRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueCategory updated = catalogueService.updateCategory(
                userId, tenantId, categoryId, request.name(), request.description());
        return ResponseEntity.ok(CatalogueCategoryResponse.from(updated));
    }

    @PatchMapping("/{categoryId}/status")
    public ResponseEntity<CatalogueCategoryResponse> updateCategoryStatus(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID categoryId,
            @Valid @RequestBody UpdateCatalogueCategoryStatusRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueCategory updated = catalogueService.updateCategoryStatus(
                userId, tenantId, categoryId, request.status());
        return ResponseEntity.ok(CatalogueCategoryResponse.from(updated));
    }
}
