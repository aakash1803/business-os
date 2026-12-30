package com.businessos.lead;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

/** A plan as it stood when it was sold. Stored with the payment as JSON. */
public record SaleTerms(
        UUID planId,
        String planName,
        String serviceName,
        BigDecimal price,
        BigDecimal gstPercent,
        List<CostLine> costLines,
        List<Step> steps) {

    public enum CostKind {
        AMOUNT,
        PERCENT
    }

    /** {@code incentive} marks the line paid to the seller; {@code visible} shows it to employees. */
    public record CostLine(
            String name, CostKind kind, BigDecimal value, boolean visible, boolean incentive) {

        /** What this line comes to on a sale at this price. */
        public BigDecimal of(BigDecimal price) {
            return kind == CostKind.AMOUNT
                    ? value
                    : price.multiply(value).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
    }

    public record Step(String title, String details) {}

    public BigDecimal incentive() {
        return costLines.stream()
                .filter(CostLine::incentive)
                .map(line -> line.of(price))
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }
}
