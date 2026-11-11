package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantPriceNotInitializedException extends RuntimeException {

    public VariantPriceNotInitializedException(UUID variantId) {
        super("Price is not initialized for variant " + variantId);
    }
}
