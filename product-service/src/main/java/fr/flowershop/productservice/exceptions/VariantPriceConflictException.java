package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantPriceConflictException extends RuntimeException {

    public VariantPriceConflictException(UUID variantId, long expectedVersion) {
        super("Price version conflict for variant " + variantId
                + " and expected version " + expectedVersion);
    }

    public VariantPriceConflictException(UUID variantId, long expectedVersion, Throwable cause) {
        super("Price version conflict for variant " + variantId
                + " and expected version " + expectedVersion, cause);
    }
}
