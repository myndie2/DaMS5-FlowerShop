package fr.flowershop.orderservice.clients;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import fr.flowershop.orderservice.ports.PaymentIntentPort;
import fr.flowershop.orderservice.services.CheckoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "flowershop.orders.payments-enabled", havingValue = "true")
public class StripePaymentIntents implements PaymentIntentPort {
    private final StripeClient client;

    @org.springframework.beans.factory.annotation.Autowired
    public StripePaymentIntents(@Value("${STRIPE_SECRET_KEY:}") String key) {
        if (!key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
            throw new IllegalArgumentException("Une clé Stripe de test est requise.");
        }
        client = new StripeClient(key);
    }

    public StripePaymentIntents(StripeClient client) { this.client = client; }

    public Intent prepare(Attempt attempt) {
        try {
            var intents = client.v1().paymentIntents();
            PaymentIntent intent;
            if (attempt.intentId() == null) {
                var params = PaymentIntentCreateParams.builder().setAmount(attempt.amount())
                        .setCurrency(attempt.currency()).addPaymentMethodType("card")
                        .putMetadata("orderId", attempt.orderId().toString())
                        .putMetadata("paymentId", attempt.paymentId().toString()).build();
                intent = intents.create(params, RequestOptions.builder()
                        .setIdempotencyKey("order-payment:" + attempt.paymentId()).build());
                // Un rejeu de création peut renvoyer la réponse historique de Stripe.
                intent = intents.retrieve(intent.getId());
            } else {
                intent = intents.retrieve(attempt.intentId());
            }
            if (!Boolean.FALSE.equals(intent.getLivemode()) || intent.getAmount() == null
                    || intent.getAmount() != attempt.amount() || !attempt.currency().equals(intent.getCurrency())
                    || intent.getMetadata() == null || !attempt.orderId().toString().equals(intent.getMetadata().get("orderId"))
                    || !attempt.paymentId().toString().equals(intent.getMetadata().get("paymentId"))
                    || intent.getId() == null || !intent.getId().startsWith("pi_")
                    || attempt.intentId() != null && !attempt.intentId().equals(intent.getId())) {
                throw unavailable();
            }
            return new Intent(intent.getId(), intent.getStatus(), intent.getClientSecret());
        } catch (StripeException ex) {
            throw unavailable();
        }
    }

    private static CheckoutException unavailable() {
        return new CheckoutException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_UNAVAILABLE", "Paiement temporairement indisponible.");
    }
}
