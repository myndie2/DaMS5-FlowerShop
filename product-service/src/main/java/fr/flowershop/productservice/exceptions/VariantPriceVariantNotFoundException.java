package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantPriceVariantNotFoundException extends RuntimeException {

    public VariantPriceVariantNotFoundException(UUID variantId) {
        super("Variant not found for price: " + variantId);
    }
}
