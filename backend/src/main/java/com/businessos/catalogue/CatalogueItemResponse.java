package com.businessos.catalogue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/**
 * Response representation of a catalogue product or service with currency-normalized price scale.
 */
public record CatalogueItemResponse(
        UUID id,
        UUID tenantId,
        UUID categoryId,
        CatalogueItemType itemType,
        String name,
        String description,
        String sku,
        BigDecimal priceAmount,
        String currencyCode,
        String unitLabel,
        Integer durationMinutes,
        boolean available,
        CatalogueItemStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public static CatalogueItemResponse from(CatalogueItem item) {
        return new CatalogueItemResponse(
                item.getId(),
                item.getTenantId(),
                item.getCategoryId(),
                item.getItemType(),
                item.getName(),
                item.getDescription(),
                item.getSku(),
                normalizePriceForPresentation(item.getPriceAmount(), item.getCurrencyCode()),
                item.getCurrencyCode(),
                item.getUnitLabel(),
                item.getDurationMinutes(),
                item.isAvailable(),
                item.getStatus(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }

    private static BigDecimal normalizePriceForPresentation(
            BigDecimal priceAmount, String currencyCode) {
        if (priceAmount == null || currencyCode == null) {
            return null;
        }
        int expectedScale = Currency.getInstance(currencyCode).getDefaultFractionDigits();
        if (expectedScale < 0) {
            return priceAmount.stripTrailingZeros();
        }
        int actualScale = Math.max(0, priceAmount.stripTrailingZeros().scale());
        if (actualScale <= expectedScale) {
            return priceAmount.setScale(expectedScale, RoundingMode.UNNECESSARY);
        }
        return priceAmount.stripTrailingZeros();
    }
}
