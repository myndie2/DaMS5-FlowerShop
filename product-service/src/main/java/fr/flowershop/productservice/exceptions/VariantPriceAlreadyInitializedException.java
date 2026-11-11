package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantPriceAlreadyInitializedException extends RuntimeException {

    public VariantPriceAlreadyInitializedException(UUID variantId) {
        super("Price is already initialized for variant " + variantId);
    }

    public VariantPriceAlreadyInitializedException(UUID variantId, Throwable cause) {
        super("Price is already initialized for variant " + variantId, cause);
    }
}
