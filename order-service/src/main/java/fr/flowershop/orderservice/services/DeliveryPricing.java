package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.AddressSnapshot;
import fr.flowershop.orderservice.models.DeliveryMode;
import org.springframework.http.HttpStatus;

import java.util.Locale;

/** Tarif vérifié à partir de l'adresse enregistrée, jamais du montant envoyé par le client. */
final class DeliveryPricing {
    private DeliveryPricing() { }

    static long shippingCents(DeliveryMode mode, AddressSnapshot address) {
        if (mode == DeliveryMode.STORE_PICKUP) { return 0; }
        if (address == null || !"FR".equals(address.getCountryCode())
                || !"montpellier".equals(address.getCity().trim().toLowerCase(Locale.ROOT))
                || !address.getPostalCode().trim().matches("34(?:000|070|080|090)")) {
            throw new CheckoutException(HttpStatus.UNPROCESSABLE_ENTITY, "DELIVERY_AREA_UNAVAILABLE",
                    "La livraison est disponible uniquement à Montpellier.");
        }
        return 300;
    }
}
