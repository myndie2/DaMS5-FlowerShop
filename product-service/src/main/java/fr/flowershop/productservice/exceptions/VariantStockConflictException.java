package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantStockConflictException extends RuntimeException {

    public VariantStockConflictException(UUID variantId, long expectedVersion) {
        super("Stock version conflict for variant " + variantId + ": " + expectedVersion);
    }

    public VariantStockConflictException(UUID variantId, long expectedVersion, Throwable cause) {
        super("Stock version conflict for variant " + variantId + ": " + expectedVersion, cause);
    }
}
