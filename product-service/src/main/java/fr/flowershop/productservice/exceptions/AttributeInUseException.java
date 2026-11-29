package fr.flowershop.productservice.exceptions;

public class AttributeInUseException extends IllegalArgumentException {
    public AttributeInUseException(String message) {
        super(message);
    }
}
