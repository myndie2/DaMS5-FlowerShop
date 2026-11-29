package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantConflictException extends RuntimeException {
    public VariantConflictException(UUID variantId, long expectedVersion) {
        super("Variant %s no longer has version %d".formatted(variantId, expectedVersion));
    }
}
