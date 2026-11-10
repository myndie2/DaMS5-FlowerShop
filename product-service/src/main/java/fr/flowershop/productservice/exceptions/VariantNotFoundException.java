package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantNotFoundException extends RuntimeException {

    public VariantNotFoundException(UUID variantId) {
        super("Variant does not exist or is deleted: " + variantId);
    }
}
