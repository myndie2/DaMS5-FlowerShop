package fr.flowershop.cartservice.clients;

import java.math.BigDecimal;
import java.util.UUID;

public interface ProductCatalogClient {

    ProductVariant getVariant(UUID variantId);

    record ProductVariant(
            UUID variantId,
            UUID productId,
            BigDecimal unitPrice,
            String currency,
            boolean available
    ) {
    }
}
