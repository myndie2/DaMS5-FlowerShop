package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantPriceProductNotFoundException extends RuntimeException {

    public VariantPriceProductNotFoundException(UUID productId) {
        super("Product not found for price: " + productId);
    }
}
