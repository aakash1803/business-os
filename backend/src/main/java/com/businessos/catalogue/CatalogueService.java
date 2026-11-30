package com.businessos.catalogue;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.BusinessCapability;
import com.businessos.tenant.TenantCapabilityService;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service layer for tenant-scoped catalogue categories, products, and services.
 */
@Service
@Profile("!test")
public class CatalogueService {

    private static final int MAX_CATEGORY_NAME_LENGTH = 64;
    private static final int MAX_CATEGORY_DESCRIPTION_LENGTH = 255;
    private static final int MAX_ITEM_NAME_LENGTH = 160;
    private static final int MAX_ITEM_DESCRIPTION_LENGTH = 2000;
    private static final int MAX_SKU_LENGTH = 64;
    private static final int MAX_UNIT_LABEL_LENGTH = 40;
    private static final BigDecimal MAX_PRICE_AMOUNT = new BigDecimal("9999999999.999");
    private static final Pattern CURRENCY_CODE_PATTERN = Pattern.compile("^[A-Z]{3}$");

    private static final Set<TenantRole> WRITE_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER);

    private static final Set<Integer> SUPPORTED_CURRENCY_FRACTION_DIGITS = Set.of(0, 2, 3);
    private static final Map<String, Currency> AVAILABLE_CURRENCIES =
            Currency.getAvailableCurrencies().stream()
                    .collect(Collectors.toUnmodifiableMap(
                            Currency::getCurrencyCode,
                            Function.identity(),
                            (first, second) -> first));

    private final TenantService tenantService;
    private final TenantCapabilityService tenantCapabilityService;
    private final TenantRepository tenantRepository;
    private final CatalogueCategoryRepository categoryRepository;
    private final CatalogueItemRepository itemRepository;

    public CatalogueService(
            TenantService tenantService,
            TenantCapabilityService tenantCapabilityService,
            TenantRepository tenantRepository,
            CatalogueCategoryRepository categoryRepository,
            CatalogueItemRepository itemRepository) {
        this.tenantService = tenantService;
        this.tenantCapabilityService = tenantCapabilityService;
        this.tenantRepository = tenantRepository;
        this.categoryRepository = categoryRepository;
        this.itemRepository = itemRepository;
    }

    @Transactional(readOnly = true)
    public List<CatalogueCategory> listCategories(
            UUID userId, UUID tenantId, CatalogueCategoryStatus statusFilter) {
        requireReadAccess(userId, tenantId);
        return categoryRepository.findAllByTenantIdAndOptionalStatus(tenantId, statusFilter);
    }

    @Transactional
    public CatalogueCategory createCategory(
            UUID userId, UUID tenantId, String name, String description) {
        requireWriteAccess(userId, tenantId);
        String normalizedName = requireTrimmed(name, "Category name", MAX_CATEGORY_NAME_LENGTH);
        String normalizedDescription =
                normalizeOptional(description, "Description", MAX_CATEGORY_DESCRIPTION_LENGTH);

        lockActiveTenant(tenantId);

        if (categoryRepository.existsByTenantIdAndNameIgnoreCase(tenantId, normalizedName)) {
            throw new ConflictException(
                    "A catalogue category named '" + normalizedName + "' already exists");
        }

        CatalogueCategory category = new CatalogueCategory(
                tenantId,
                normalizedName,
                normalizedDescription,
                CatalogueCategoryStatus.ACTIVE);
        try {
            return categoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "A catalogue category named '" + normalizedName + "' already exists");
        }
    }

    @Transactional
    public CatalogueCategory updateCategory(
            UUID userId, UUID tenantId, UUID categoryId, String name, String description) {
        requireWriteAccess(userId, tenantId);
        String normalizedName = requireTrimmed(name, "Category name", MAX_CATEGORY_NAME_LENGTH);
        String normalizedDescription =
                normalizeOptional(description, "Description", MAX_CATEGORY_DESCRIPTION_LENGTH);

        lockActiveTenant(tenantId);

        CatalogueCategory category = categoryRepository
                .findByIdAndTenantIdForUpdate(categoryId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue category not found"));

        if (categoryRepository.existsByTenantIdAndNameIgnoreCaseExcludingId(
                tenantId, normalizedName, categoryId)) {
            throw new ConflictException(
                    "A catalogue category named '" + normalizedName + "' already exists");
        }

        category.setName(normalizedName);
        category.setDescription(normalizedDescription);
        try {
            return categoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "A catalogue category named '" + normalizedName + "' already exists");
        }
    }

    @Transactional
    public CatalogueCategory updateCategoryStatus(
            UUID userId, UUID tenantId, UUID categoryId, CatalogueCategoryStatus status) {
        requireWriteAccess(userId, tenantId);
        if (status == null) {
            throw new BadRequestException("Category status is required");
        }

        CatalogueCategory category = categoryRepository
                .findByIdAndTenantIdForUpdate(categoryId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue category not found"));
        category.setStatus(status);
        return categoryRepository.saveAndFlush(category);
    }

    @Transactional(readOnly = true)
    public Page<CatalogueItem> listItems(
            UUID userId,
            UUID tenantId,
            String search,
            CatalogueItemType itemType,
            UUID categoryId,
            CatalogueItemStatus status,
            Boolean available,
            Pageable pageable) {
        requireReadAccess(userId, tenantId);
        return itemRepository.searchByTenantId(
                tenantId,
                search,
                itemType,
                categoryId,
                status,
                available,
                resolvePageable(pageable));
    }

    @Transactional(readOnly = true)
    public CatalogueItem getItem(UUID userId, UUID tenantId, UUID itemId) {
        requireReadAccess(userId, tenantId);
        return itemRepository.findByIdAndTenantId(itemId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue item not found"));
    }

    @Transactional
    public CatalogueItem createItem(UUID userId, UUID tenantId, CatalogueItemInput input) {
        requireWriteAccess(userId, tenantId);
        ValidatedItemFields fields = validateItemInput(input);

        lockActiveTenant(tenantId);
        validateCategoryForItem(tenantId, fields.categoryId(), CatalogueItemStatus.ACTIVE);

        if (fields.sku() != null
                && itemRepository.existsByTenantIdAndSkuIgnoreCase(tenantId, fields.sku())) {
            throw new ConflictException("An item with SKU '" + fields.sku() + "' already exists");
        }

        CatalogueItem item = new CatalogueItem(
                tenantId,
                fields.itemType(),
                fields.name(),
                CatalogueItemStatus.ACTIVE);
        applyValidatedFields(item, fields);
        item.setAvailable(input.available() != null ? input.available() : true);

        try {
            return itemRepository.saveAndFlush(item);
        } catch (DataIntegrityViolationException ex) {
            throw translateConstraintViolation(ex, fields.sku());
        }
    }

    @Transactional
    public CatalogueItem updateItem(
            UUID userId, UUID tenantId, UUID itemId, CatalogueItemInput input) {
        requireWriteAccess(userId, tenantId);
        ValidatedItemFields fields = validateItemInput(input);

        lockActiveTenant(tenantId);

        CatalogueItem item = itemRepository.findByIdAndTenantIdForUpdate(itemId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue item not found"));

        validateCategoryForItem(tenantId, fields.categoryId(), item.getStatus());

        if (fields.sku() != null
                && itemRepository.existsByTenantIdAndSkuIgnoreCaseExcludingId(
                        tenantId, fields.sku(), itemId)) {
            throw new ConflictException("An item with SKU '" + fields.sku() + "' already exists");
        }

        if (Boolean.TRUE.equals(input.available())
                && item.getStatus() != CatalogueItemStatus.ACTIVE) {
            throw new ConflictException("Inactive catalogue items cannot be marked available");
        }

        // Clear type-specific properties before switching itemType to prevent setter invariant clashes.
        item.setSku(null);
        item.setDurationMinutes(null);
        item.setItemType(fields.itemType());
        applyValidatedFields(item, fields);
        if (input.available() != null) {
            item.setAvailable(input.available());
        }

        try {
            return itemRepository.saveAndFlush(item);
        } catch (DataIntegrityViolationException ex) {
            throw translateConstraintViolation(ex, fields.sku());
        }
    }

    @Transactional
    public CatalogueItem updateItemStatus(
            UUID userId, UUID tenantId, UUID itemId, CatalogueItemStatus status) {
        requireWriteAccess(userId, tenantId);
        if (status == null) {
            throw new BadRequestException("Catalogue item status is required");
        }

        CatalogueItem item = itemRepository.findByIdAndTenantIdForUpdate(itemId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue item not found"));

        if (status == CatalogueItemStatus.ACTIVE && item.getCategoryId() != null) {
            validateCategoryForItem(tenantId, item.getCategoryId(), CatalogueItemStatus.ACTIVE);
        }

        item.setStatus(status);
        return itemRepository.saveAndFlush(item);
    }

    @Transactional
    public CatalogueItem updateItemAvailability(
            UUID userId, UUID tenantId, UUID itemId, boolean available) {
        requireWriteAccess(userId, tenantId);

        CatalogueItem item = itemRepository.findByIdAndTenantIdForUpdate(itemId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue item not found"));

        if (available && item.getStatus() != CatalogueItemStatus.ACTIVE) {
            throw new ConflictException("Inactive catalogue items cannot be marked available");
        }

        item.setAvailable(available);
        return itemRepository.saveAndFlush(item);
    }

    private void requireReadAccess(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.CATALOGUE);
    }

    private void requireWriteAccess(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, WRITE_ROLES);
        tenantCapabilityService.requireCapabilityEnabled(tenantId, BusinessCapability.CATALOGUE);
    }

    private void lockActiveTenant(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }

    private void validateCategoryForItem(
            UUID tenantId, UUID categoryId, CatalogueItemStatus targetItemStatus) {
        if (categoryId == null) {
            return;
        }
        CatalogueCategory category = categoryRepository.findByIdAndTenantId(categoryId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Catalogue category not found"));
        if (targetItemStatus == CatalogueItemStatus.ACTIVE
                && category.getStatus() != CatalogueCategoryStatus.ACTIVE) {
            throw new BadRequestException(
                    "Cannot assign an inactive category to an active catalogue item");
        }
    }

    private static ValidatedItemFields validateItemInput(CatalogueItemInput input) {
        if (input == null) {
            throw new BadRequestException("Catalogue item details are required");
        }
        if (input.itemType() == null) {
            throw new BadRequestException("Item type is required");
        }

        String name = requireTrimmed(input.name(), "Item name", MAX_ITEM_NAME_LENGTH);
        String description =
                normalizeOptional(input.description(), "Description", MAX_ITEM_DESCRIPTION_LENGTH);
        String unitLabel =
                normalizeOptional(input.unitLabel(), "Unit label", MAX_UNIT_LABEL_LENGTH);
        String sku = normalizeOptional(input.sku(), "SKU", MAX_SKU_LENGTH);

        if (sku != null && input.itemType() == CatalogueItemType.SERVICE) {
            throw new BadRequestException("SKU is not supported for service items");
        }

        Integer durationMinutes = input.durationMinutes();
        if (durationMinutes != null) {
            if (input.itemType() == CatalogueItemType.PRODUCT) {
                throw new BadRequestException("Duration is not supported for product items");
            }
            if (durationMinutes <= 0) {
                throw new BadRequestException("Service duration must be greater than zero minutes");
            }
        }

        BigDecimal priceAmount = input.priceAmount();
        String currencyCode = normalizeOptional(input.currencyCode(), "Currency code", 3);
        if (currencyCode != null) {
            currencyCode = currencyCode.toUpperCase(Locale.ROOT);
        }

        if ((priceAmount == null) != (currencyCode == null)) {
            throw new BadRequestException(
                    "Price amount and currency code must either both be provided or both be omitted");
        }

        if (priceAmount != null) {
            if (!CURRENCY_CODE_PATTERN.matcher(currencyCode).matches()) {
                throw new BadRequestException("Currency code must be a valid 3-letter ISO-4217 code");
            }
            Currency currency = AVAILABLE_CURRENCIES.get(currencyCode);
            if (currency == null) {
                throw new BadRequestException("Unsupported ISO-4217 currency code: " + currencyCode);
            }
            int maxFractionDigits = currency.getDefaultFractionDigits();
            if (!SUPPORTED_CURRENCY_FRACTION_DIGITS.contains(maxFractionDigits)) {
                throw new BadRequestException(
                        "Unsupported currency precision for ISO-4217 code: " + currencyCode);
            }
            if (priceAmount.compareTo(BigDecimal.ZERO) < 0) {
                throw new BadRequestException("Price amount must not be negative");
            }
            int actualScale = Math.max(0, priceAmount.stripTrailingZeros().scale());
            if (actualScale > maxFractionDigits) {
                throw new BadRequestException(
                        currencyCode + " supports at most " + maxFractionDigits + " decimal places");
            }
            if (priceAmount.compareTo(MAX_PRICE_AMOUNT) > 0) {
                throw new BadRequestException("Price amount exceeds the maximum supported value");
            }
        }

        return new ValidatedItemFields(
                input.itemType(),
                name,
                description,
                input.categoryId(),
                sku,
                priceAmount,
                currencyCode,
                unitLabel,
                durationMinutes);
    }

    private static void applyValidatedFields(CatalogueItem item, ValidatedItemFields fields) {
        item.setName(fields.name());
        item.setDescription(fields.description());
        item.setCategoryId(fields.categoryId());
        item.setSku(fields.sku());
        item.setPricing(fields.priceAmount(), fields.currencyCode());
        item.setUnitLabel(fields.unitLabel());
        item.setDurationMinutes(fields.durationMinutes());
    }

    private static RuntimeException translateConstraintViolation(
            DataIntegrityViolationException ex, String sku) {
        String message = ex.getMostSpecificCause() != null
                ? ex.getMostSpecificCause().getMessage()
                : ex.getMessage();
        if (message != null && message.contains("uk_catalogue_item_tenant_sku")) {
            return new ConflictException("An item with SKU '" + sku + "' already exists");
        }
        return ex;
    }

    private static String requireTrimmed(String value, String fieldName, int maxLength) {
        if (value == null) {
            throw new BadRequestException(fieldName + " is required");
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new BadRequestException(fieldName + " is required");
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(fieldName + " must not exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    private static String normalizeOptional(String value, String fieldName, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(fieldName + " must not exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    private static Pageable resolvePageable(Pageable pageable) {
        Sort defaultSort = Sort.by(Sort.Direction.ASC, "name");
        if (pageable == null) {
            return PageRequest.of(0, 20, defaultSort);
        }
        if (pageable.getSort().isUnsorted()) {
            return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), defaultSort);
        }
        return pageable;
    }

    private record ValidatedItemFields(
            CatalogueItemType itemType,
            String name,
            String description,
            UUID categoryId,
            String sku,
            BigDecimal priceAmount,
            String currencyCode,
            String unitLabel,
            Integer durationMinutes) {}

    public record CatalogueItemInput(
            CatalogueItemType itemType,
            String name,
            String description,
            UUID categoryId,
            String sku,
            BigDecimal priceAmount,
            String currencyCode,
            String unitLabel,
            Integer durationMinutes,
            Boolean available) {}
}
