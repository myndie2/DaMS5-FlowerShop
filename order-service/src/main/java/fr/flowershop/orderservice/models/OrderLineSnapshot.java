package fr.flowershop.orderservice.models;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Données déjà revalidées côté serveur (future intégration panier/catalogue, #62). */
public record OrderLineSnapshot(UUID productId, UUID variantId, String sku, String label,
                                int quantity, long unitPriceCents, BigDecimal vatRate,
                                long discountCents) {
    public OrderLineSnapshot {
        Objects.requireNonNull(productId);
        Objects.requireNonNull(variantId);
        ModelChecks.text(sku, 100);
        ModelChecks.text(label, 250);
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantité strictement positive requise.");
        }
        Money.nonNegative(unitPriceCents);
        Money.nonNegative(discountCents);
        if (vatRate == null || vatRate.signum() < 0 || vatRate.compareTo(new BigDecimal("100")) > 0
                || vatRate.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Taux de TVA invalide.");
        }
        if (discountCents > Math.multiplyExact(unitPriceCents, quantity)) {
            throw new IllegalArgumentException("Remise supérieure au montant de la ligne.");
        }
    }

    public long totalCents() {
        return Math.subtractExact(Math.multiplyExact(unitPriceCents, quantity), discountCents);
    }
}
