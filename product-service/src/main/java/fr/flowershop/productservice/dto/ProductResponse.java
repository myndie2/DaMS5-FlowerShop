package fr.flowershop.productservice.dto;

import java.util.List;
import java.util.UUID;

public record ProductResponse(
        UUID productId,
        UUID vatId,
        List<UUID> categoryIds,
        boolean active,
        UUID languageId,
        String name,
        String description
) {
}