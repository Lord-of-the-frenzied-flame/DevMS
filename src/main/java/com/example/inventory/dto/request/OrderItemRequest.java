package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "One product line inside an order")
public record OrderItemRequest(

        @Schema(example = "1")
        @NotNull(message = "Product id is required")
        @Positive(message = "Product id must be positive")
        Long productId,

        @Schema(example = "2")
        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity
) {
}
