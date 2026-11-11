package fr.flowershop.productservice.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record VariantPriceResponse(
        UUID variantId,
        BigDecimal amountHt,
        UUID vatId,
        BigDecimal vatRate,
        BigDecimal amountTtc,
        String currency,
        Instant updatedAt,
        long version
) {
}
