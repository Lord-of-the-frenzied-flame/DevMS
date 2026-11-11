package com.example.inventory.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle of an order.
 *
 * <pre>
 * PENDING  ──► CONFIRMED ──► SHIPPED ──► DELIVERED
 *    │            │
 *    └────────────┴──► CANCELLED
 * </pre>
 *
 * DELIVERED and CANCELLED are final states. Because CANCELLED is final,
 * an order can be cancelled (and its stock restored) only once, which
 * prevents double-restocking.
 */
public enum OrderStatus {
    PENDING,
    CONFIRMED,
    SHIPPED,
    DELIVERED,
    CANCELLED;

    /** Returns the statuses this status is allowed to move to. */
    public Set<OrderStatus> allowedNextStatuses() {
        return switch (this) {
            case PENDING -> EnumSet.of(CONFIRMED, CANCELLED);
            case CONFIRMED -> EnumSet.of(SHIPPED, CANCELLED);
            case SHIPPED -> EnumSet.of(DELIVERED);
            case DELIVERED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canTransitionTo(OrderStatus next) {
        return allowedNextStatuses().contains(next);
    }
}
