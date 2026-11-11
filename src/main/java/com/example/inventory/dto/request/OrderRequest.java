package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

@Schema(description = "Data for placing a new order")
public record OrderRequest(

        @Schema(example = "1")
        @NotNull(message = "Customer id is required")
        @Positive(message = "Customer id must be positive")
        Long customerId,

        @NotEmpty(message = "Order must contain at least one product")
        List<@Valid @NotNull(message = "Order item cannot be null") OrderItemRequest> items
) {
}
