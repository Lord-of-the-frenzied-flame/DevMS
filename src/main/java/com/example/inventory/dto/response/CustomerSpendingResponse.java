package com.example.inventory.dto.response;

import java.math.BigDecimal;

/** Spending summary of one customer; cancelled orders are not counted. */
public record CustomerSpendingResponse(
        Long customerId,
        String customerName,
        long orderCount,
        BigDecimal totalSpent
) {
}
