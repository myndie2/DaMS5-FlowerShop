package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantStockAlreadyInitializedException extends RuntimeException {

    public VariantStockAlreadyInitializedException(UUID variantId) {
        super("Stock is already initialized for variant: " + variantId);
    }

    public VariantStockAlreadyInitializedException(UUID variantId, Throwable cause) {
        super("Stock is already initialized for variant: " + variantId, cause);
    }
}
