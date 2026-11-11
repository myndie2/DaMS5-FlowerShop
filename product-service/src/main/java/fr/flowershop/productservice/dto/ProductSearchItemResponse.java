package fr.flowershop.productservice.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

// Informations affichées dans une liste de produits.
public record ProductSearchItemResponse(
        UUID productId,
        UUID vatId,
        List<UUID> categoryIds,
        boolean active,
        UUID languageId,
        String name,
        String description,
        BigDecimal fromPriceTtc,
        String currency
) {
}