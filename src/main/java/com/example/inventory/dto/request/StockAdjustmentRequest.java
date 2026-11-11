package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Change stock by a positive (restock) or negative (write-off) amount")
public record StockAdjustmentRequest(

        @Schema(example = "10", description = "Positive to add stock, negative to remove stock")
        @NotNull(message = "Adjustment is required")
        Integer adjustment
) {
}
