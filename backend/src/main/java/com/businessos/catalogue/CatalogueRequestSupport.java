package com.businessos.catalogue;

import com.businessos.catalogue.CatalogueService.CatalogueItemInput;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

/**
 * Shared normalization and request-mapping helpers for catalogue DTOs.
 */
final class CatalogueRequestSupport {

    private CatalogueRequestSupport() {}

    static String trimRequiredOrNull(String value) {
        return value != null ? value.trim() : null;
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static String normalizeCurrencyCode(String currencyCode) {
        String trimmed = trimToNull(currencyCode);
        return trimmed != null ? trimmed.toUpperCase(Locale.ROOT) : null;
    }

    static CatalogueItemInput toServiceInput(
            CatalogueItemType itemType,
            String name,
            String description,
            UUID categoryId,
            String sku,
            BigDecimal priceAmount,
            String currencyCode,
            String unitLabel,
            Integer durationMinutes,
            Boolean available) {
        return new CatalogueItemInput(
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
