package com.businessos.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

/**
 * Shared DTO normalization and currency-scale presentation helpers for order APIs.
 */
final class OrderRequestSupport {

    private OrderRequestSupport() {}

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static BigDecimal normalizeAmountForPresentation(BigDecimal amount, String currencyCode) {
        if (amount == null || currencyCode == null) {
            return amount;
        }
        int expectedScale = Currency.getInstance(currencyCode).getDefaultFractionDigits();
        if (expectedScale < 0) {
            return amount.stripTrailingZeros();
        }
        int actualScale = Math.max(0, amount.stripTrailingZeros().scale());
        if (actualScale <= expectedScale) {
            return amount.setScale(expectedScale, RoundingMode.UNNECESSARY);
        }
        return amount.stripTrailingZeros();
    }
}
