package com.example.inventory.dto.response;

/** A product and how many customers have it in their favourites. */
public record PopularProductResponse(
        Long productId,
        String productName,
        long favoriteCount
) {
}
