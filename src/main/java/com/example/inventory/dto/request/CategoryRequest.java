package com.example.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Data for creating or updating a category")
public record CategoryRequest(

        @Schema(example = "Wallets")
        @NotBlank(message = "Category name cannot be blank")
        @Size(max = 100, message = "Category name must be at most 100 characters")
        String name,

        @Schema(example = "Handmade leather wallets")
        @Size(max = 500, message = "Description must be at most 500 characters")
        String description
) {
}
