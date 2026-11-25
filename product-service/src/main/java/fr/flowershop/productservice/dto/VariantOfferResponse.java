package fr.flowershop.productservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

// Projection publique : aucune quantité exacte ni donnée de gestion.
public record VariantOfferResponse(
        UUID variantId,
        BigDecimal amountTtc,
        String currency,
        boolean available
) {
}
