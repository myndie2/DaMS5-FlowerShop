package fr.flowershop.productservice.exceptions;

public class VatConflictException extends RuntimeException {
    public VatConflictException() {
        super("The VAT rate has changed");
    }
}
