package fr.flowershop.productservice.exceptions;

public class DuplicateVariantSkuException extends IllegalArgumentException {
    public DuplicateVariantSkuException() {
        super("Variant SKU already exists");
    }
}
