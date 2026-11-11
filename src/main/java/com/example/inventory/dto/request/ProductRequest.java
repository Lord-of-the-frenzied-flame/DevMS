package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Data for creating or updating a product")
public record ProductRequest(

        @Schema(example = "Classic Bifold Wallet")
        @NotBlank(message = "Product name cannot be blank")
        @Size(max = 150, message = "Product name must be at most 150 characters")
        String name,

        @Schema(example = "Slim bifold wallet in vegetable-tanned leather")
        @Size(max = 1000, message = "Description must be at most 1000 characters")
        String description,

        @Schema(example = "45.00")
        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", message = "Price must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "Price can have at most 2 decimal places")
        BigDecimal price,

        @Schema(example = "30")
        @NotNull(message = "Stock quantity is required")
        @Min(value = 0, message = "Stock quantity cannot be negative")
        Integer stockQuantity,

        @Schema(example = "1")
        @NotNull(message = "Category id is required")
        @Positive(message = "Category id must be positive")
        Long categoryId
) {
}
