package fr.flowershop.orderservice.models;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Première version EUR uniquement. Aucun double/float dans les montants. */
public final class Money {
    public static final String CURRENCY = "eur";

    private Money() {
    }

    public static long toCents(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Le montant doit être positif ou nul.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
    }

    public static BigDecimal fromCents(long cents) {
        nonNegative(cents);
        return BigDecimal.valueOf(cents, 2);
    }

    public static long nonNegative(long cents) {
        if (cents < 0) {
            throw new IllegalArgumentException("Le montant doit être positif ou nul.");
        }
        return cents;
    }

    public static long positive(long cents) {
        if (cents <= 0) {
            throw new IllegalArgumentException("Le montant doit être strictement positif.");
        }
        return cents;
    }
}
