package fr.flowershop.orderservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("flowershop.orders")
public record CheckoutProperties(boolean creationEnabled, Long shippingCents, Duration paymentWindow,
                                  String cartBaseUrl, String catalogBaseUrl,
                                  String userBaseUrl, String promotionBaseUrl) {
    public CheckoutProperties {
        if (paymentWindow == null) {
            paymentWindow = Duration.ofMinutes(30);
        }
        if (paymentWindow.isNegative() || paymentWindow.isZero() || paymentWindow.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Fenêtre de paiement invalide.");
        }
        if (shippingCents != null && shippingCents < 0) {
            throw new IllegalArgumentException("Frais de livraison invalides.");
        }
    }
}
