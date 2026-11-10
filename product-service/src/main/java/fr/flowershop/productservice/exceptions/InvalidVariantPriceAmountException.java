package fr.flowershop.productservice.exceptions;

import java.math.BigDecimal;

public class InvalidVariantPriceAmountException extends RuntimeException {

    public InvalidVariantPriceAmountException(BigDecimal amountHt) {
        super("Invalid price amount: " + amountHt);
    }
}
