package com.businessos.catalogue;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.common.BadRequestException;
import com.businessos.common.PageResponse;
import jakarta.validation.Valid;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
 * Tenant-scoped REST endpoints for managing products and services in the catalogue.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/catalogue/items")
public class CatalogueItemController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "name",
            "itemType",
            "priceAmount",
            "currencyCode",
            "status",
            "available",
            "createdAt",
            "updatedAt");

    private final CatalogueService catalogueService;

    public CatalogueItemController(CatalogueService catalogueService) {
        this.catalogueService = catalogueService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<CatalogueItemResponse>> listItems(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Sort sort,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) CatalogueItemType itemType,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) CatalogueItemStatus status,
            @RequestParam(required = false) Boolean available) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        Pageable pageable = buildPageable(page, size, sort);
        Page<CatalogueItem> items = catalogueService.listItems(
                userId, tenantId, search, itemType, categoryId, status, available, pageable);
        return ResponseEntity.ok(PageResponse.from(items, CatalogueItemResponse::from));
    }

    @PostMapping
    public ResponseEntity<CatalogueItemResponse> createItem(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateCatalogueItemRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueItem created =
                catalogueService.createItem(userId, tenantId, request.toServiceInput());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CatalogueItemResponse.from(created));
    }

    @GetMapping("/{itemId}")
    public ResponseEntity<CatalogueItemResponse> getItem(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueItem item = catalogueService.getItem(userId, tenantId, itemId);
        return ResponseEntity.ok(CatalogueItemResponse.from(item));
    }

    @PutMapping("/{itemId}")
    public ResponseEntity<CatalogueItemResponse> updateItem(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateCatalogueItemRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueItem updated =
                catalogueService.updateItem(userId, tenantId, itemId, request.toServiceInput());
        return ResponseEntity.ok(CatalogueItemResponse.from(updated));
    }

    @PatchMapping("/{itemId}/status")
    public ResponseEntity<CatalogueItemResponse> updateItemStatus(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateCatalogueItemStatusRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueItem updated =
                catalogueService.updateItemStatus(userId, tenantId, itemId, request.status());
        return ResponseEntity.ok(CatalogueItemResponse.from(updated));
    }

    @PatchMapping("/{itemId}/availability")
    public ResponseEntity<CatalogueItemResponse> updateItemAvailability(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateCatalogueItemAvailabilityRequest request) {
        UUID userId = AuthenticatedUserPrincipal.requireUserId(principal);
        CatalogueItem updated = catalogueService.updateItemAvailability(
                userId, tenantId, itemId, request.available());
        return ResponseEntity.ok(CatalogueItemResponse.from(updated));
    }

    private static Pageable buildPageable(int page, int size, Sort sort) {
        if (page < 0) {
            throw new BadRequestException("Page index must be greater than or equal to 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (sort == null || sort.isUnsorted()) {
            return PageRequest.of(page, size);
        }
        for (Sort.Order order : sort) {
            if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort field: " + order.getProperty());
            }
        }
        return PageRequest.of(page, size, sort);
    }
}
