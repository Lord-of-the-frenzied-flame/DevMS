package com.example.inventory.dto.request;

import com.example.inventory.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "New status for an order")
public record OrderStatusUpdateRequest(

        @Schema(example = "CONFIRMED")
        @NotNull(message = "Status is required")
        OrderStatus status
) {
}
