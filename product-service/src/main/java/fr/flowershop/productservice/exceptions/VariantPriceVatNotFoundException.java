package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantPriceVatNotFoundException extends RuntimeException {

    public VariantPriceVatNotFoundException(UUID vatId) {
        super("VAT rate not found for price: " + vatId);
    }
}
