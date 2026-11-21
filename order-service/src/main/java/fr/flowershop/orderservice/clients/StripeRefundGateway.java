package fr.flowershop.orderservice.clients;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import fr.flowershop.orderservice.ports.RefundGateway;
import fr.flowershop.orderservice.services.CheckoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "flowershop.orders.refunds-enabled", havingValue = "true")
public class StripeRefundGateway implements RefundGateway {
    private final StripeClient client;
    public StripeRefundGateway(@Value("${STRIPE_SECRET_KEY:}") String key) {
        if (!key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
            throw new IllegalArgumentException("Une clé Stripe de test est requise.");
        }
        client = new StripeClient(key);
    }

    @Override
    public Result execute(Attempt attempt) {
        try {
            var intents = client.v1().paymentIntents();
            var payment = intents.retrieve(attempt.paymentIntent());
            if (!Boolean.FALSE.equals(payment.getLivemode()) || !"succeeded".equals(payment.getStatus())
                    || !attempt.currency().equals(payment.getCurrency())) { throw CheckoutException.unavailable(); }
            var api = client.v1().refunds();
            com.stripe.model.Refund remote;
            if (attempt.stripeRefundId() == null) {
                var params = RefundCreateParams.builder().setPaymentIntent(attempt.paymentIntent())
                        .setAmount(attempt.amount()).putMetadata("refundId", attempt.refundId().toString()).build();
                remote = api.create(params, RequestOptions.builder()
                        .setIdempotencyKey("order-refund:" + attempt.refundId()).build());
                remote = api.retrieve(remote.getId());
            } else {
                remote = api.retrieve(attempt.stripeRefundId());
            }
            if (remote.getId() == null || !remote.getId().startsWith("re_")
                    || !attempt.paymentIntent().equals(remote.getPaymentIntent())
                    || !Long.valueOf(attempt.amount()).equals(remote.getAmount())
                    || !attempt.currency().equals(remote.getCurrency()) || remote.getMetadata() == null
                    || !attempt.refundId().toString().equals(remote.getMetadata().get("refundId"))) {
                throw CheckoutException.unavailable();
            }
            return new Result(remote.getId(), remote.getStatus());
        } catch (StripeException exception) {
            throw CheckoutException.unavailable();
        }
    }
}
