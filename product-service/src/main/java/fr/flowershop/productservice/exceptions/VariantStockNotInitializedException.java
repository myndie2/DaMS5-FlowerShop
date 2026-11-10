package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantStockNotInitializedException extends RuntimeException {

    public VariantStockNotInitializedException(UUID variantId) {
        super("Stock is not initialized for variant: " + variantId);
    }
}
