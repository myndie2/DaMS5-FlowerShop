package fr.flowershop.productservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record VatResponse(
        UUID vatId,
        String label,
        BigDecimal rate,
        String country,
        long version
) {
}