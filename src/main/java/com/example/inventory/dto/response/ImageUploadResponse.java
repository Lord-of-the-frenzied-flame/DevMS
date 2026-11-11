package com.example.inventory.dto.response;

public record ImageUploadResponse(
        Long productId,
        String imagePath,
        String imageUrl,
        String contentType,
        long sizeBytes
) {
}
