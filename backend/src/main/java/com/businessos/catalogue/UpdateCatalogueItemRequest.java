package com.businessos.catalogue;

import com.businessos.catalogue.CatalogueService.CatalogueItemInput;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request payload for updating a catalogue product or service.
 */
public record UpdateCatalogueItemRequest(
        @NotNull(message = "Item type is required") CatalogueItemType itemType,
        @NotBlank(message = "Item name is required")
        @Size(max = 160, message = "Item name must not exceed 160 characters")
        String name,
        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,
        UUID categoryId,
        @Size(max = 64, message = "SKU must not exceed 64 characters")
        String sku,
        @DecimalMin(value = "0.0", inclusive = true, message = "Price amount must not be negative")
        @Digits(
                integer = 10,
                fraction = 3,
                message = "Price amount supports at most 10 integer digits and 3 decimal places")
        BigDecimal priceAmount,
        @Size(min = 3, max = 3, message = "Currency code must be a 3-letter ISO-4217 code")
        String currencyCode,
        @Size(max = 40, message = "Unit label must not exceed 40 characters")
        String unitLabel,
        @Positive(message = "Duration must be greater than zero minutes")
        Integer durationMinutes,
        Boolean available) {

    public UpdateCatalogueItemRequest {
        name = CatalogueRequestSupport.trimRequiredOrNull(name);
        description = CatalogueRequestSupport.trimToNull(description);
        sku = CatalogueRequestSupport.trimToNull(sku);
        currencyCode = CatalogueRequestSupport.normalizeCurrencyCode(currencyCode);
        unitLabel = CatalogueRequestSupport.trimToNull(unitLabel);
    }

    @AssertTrue(message = "SKU is not supported for service items")
    public boolean isSkuValidForType() {
        return itemType != CatalogueItemType.SERVICE || sku == null;
    }

    @AssertTrue(message = "Duration is not supported for product items")
    public boolean isDurationValidForType() {
        return itemType != CatalogueItemType.PRODUCT || durationMinutes == null;
    }

    @AssertTrue(
            message = "Price amount and currency code must either both be provided or both be omitted")
    public boolean isPricingPairValid() {
        return (priceAmount == null) == (currencyCode == null);
    }

    CatalogueItemInput toServiceInput() {
        return CatalogueRequestSupport.toServiceInput(
                itemType,
                name,
                description,
                categoryId,
                sku,
                priceAmount,
                currencyCode,
                unitLabel,
                durationMinutes,
                available);
    }
}
