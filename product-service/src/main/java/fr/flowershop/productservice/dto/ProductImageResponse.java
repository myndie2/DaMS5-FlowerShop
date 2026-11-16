package fr.flowershop.productservice.dto;

import java.time.Instant;
import java.util.UUID;

public record ProductImageResponse(
        UUID imageId,
        UUID variantId,
        String url,
        int position,
        String contentType,
        long sizeBytes,
        Instant createdAt
) {
}