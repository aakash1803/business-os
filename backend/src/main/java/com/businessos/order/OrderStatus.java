package com.businessos.order;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle states for a tenant-scoped {@link SalesOrder}.
 */
public enum OrderStatus {
    PENDING,
    CONFIRMED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    private static final Set<OrderStatus> PENDING_TARGETS =
            EnumSet.of(CONFIRMED, IN_PROGRESS, COMPLETED, CANCELLED);
    private static final Set<OrderStatus> CONFIRMED_TARGETS =
            EnumSet.of(IN_PROGRESS, COMPLETED, CANCELLED);
    private static final Set<OrderStatus> IN_PROGRESS_TARGETS =
            EnumSet.of(COMPLETED, CANCELLED);

    public boolean isTerminal() {
        return this == COMPLETED || this == CANCELLED;
    }

    public boolean canTransitionTo(OrderStatus target) {
        if (target == null || target == this) {
            return false;
        }
        return switch (this) {
            case PENDING -> PENDING_TARGETS.contains(target);
            case CONFIRMED -> CONFIRMED_TARGETS.contains(target);
            case IN_PROGRESS -> IN_PROGRESS_TARGETS.contains(target);
            case COMPLETED, CANCELLED -> false;
        };
    }
}
