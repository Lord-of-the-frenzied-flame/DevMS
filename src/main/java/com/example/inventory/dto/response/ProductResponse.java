package com.example.inventory.dto.response;

import com.example.inventory.entity.Product;

import java.math.BigDecimal;

public record ProductResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        Integer stockQuantity,
        String imagePath,
        String imageUrl,
        Long categoryId,
        String categoryName
) {

    public static ProductResponse from(Product product) {
        String imageUrl = product.getImagePath() == null
                ? null
                : "/api/products/" + product.getId() + "/image";
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getStockQuantity(),
                product.getImagePath(),
                imageUrl,
                product.getCategory().getId(),
                product.getCategory().getName()
        );
    }
}
