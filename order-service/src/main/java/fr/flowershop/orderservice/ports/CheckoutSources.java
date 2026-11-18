package fr.flowershop.orderservice.ports;

import fr.flowershop.orderservice.models.AddressSnapshot;
import fr.flowershop.orderservice.models.OrderLineSnapshot;

import java.util.List;
import java.util.UUID;

/** Frontières HTTP : aucun accès aux bases des autres services et aucun panier fictif en production. */
public final class CheckoutSources {
    private CheckoutSources() {
    }

    // Ne pas utiliser de record/toString automatique qui imprimerait le jeton.
    public static final class Caller {
        private final String subject;
        private final String bearerToken;
        private final long startedAt = System.nanoTime();

        public Caller(String subject, String bearerToken) {
            this.subject = subject;
            this.bearerToken = bearerToken;
        }

        public String subject() { return subject; }
        public String bearerToken() { return bearerToken; }
        public void checkBudget() {
            if (System.nanoTime() - startedAt > java.time.Duration.ofSeconds(20).toNanos()) {
                throw fr.flowershop.orderservice.services.CheckoutException.unavailable();
            }
        }
    }

    public record CartLine(UUID variantId, int quantity) { }
    public record Cart(UUID id, long version, String ownerSubject, List<CartLine> items) { }

    public interface CartSource {
        Cart load(UUID cartId, Caller caller);
    }

    public interface CatalogSource {
        // Prix, produit actif et stock relus côté serveur, jamais depuis le panier/client.
        OrderLineSnapshot revalidate(CartLine line, Caller caller);
    }

    public interface AddressSource {
        AddressSnapshot loadOwned(UUID addressId, Caller caller);
    }

    public interface PromotionSource {
        // Retourne une remise en centimes par ligne, y compris les zéros non éligibles.
        List<Long> discounts(String code, List<OrderLineSnapshot> lines, Caller caller);
    }
}
