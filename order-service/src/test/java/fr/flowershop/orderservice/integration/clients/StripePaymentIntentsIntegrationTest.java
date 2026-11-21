package fr.flowershop.orderservice.integration.clients;

import fr.flowershop.orderservice.clients.StripePaymentIntents;

import org.junit.jupiter.api.Tag;
import com.stripe.StripeClient;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.orderservice.ports.PaymentIntentPort.Attempt;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class StripePaymentIntentsIntegrationTest {
    @Test void sdkSendsServerAmountAndStableKeyThenRetrievesCurrentIntent() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var payment = UUID.randomUUID();
        var order = UUID.randomUUID();
        var calls = new java.util.concurrent.CopyOnWriteArrayList<String>();
        server.createContext("/v1/payment_intents", exchange -> {
            calls.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            if ("POST".equals(exchange.getRequestMethod())) {
                calls.add(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
                calls.add(URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8));
            }
            byte[] data = """
                    {"id":"pi_demo","object":"payment_intent","amount":2500,"currency":"eur","livemode":false,
                     "status":"requires_payment_method","client_secret":"demo_secret","metadata":{"paymentId":"%s","orderId":"%s"}}
                    """.formatted(payment, order).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, data.length);
            exchange.getResponseBody().write(data);
            exchange.close();
        });
        server.start();
        try {
            var sdk = StripeClient.builder().setApiKey("sk_test_fixture")
                    .setApiBase("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var adapter = new StripePaymentIntents(sdk);
            assertEquals("demo_secret", adapter.prepare(new Attempt(payment, order, 2500, "eur", null)).clientSecret());
            adapter.prepare(new Attempt(payment, order, 2500, "eur", "pi_demo"));
            assertEquals(List.of("POST /v1/payment_intents", "order-payment:" + payment), calls.subList(0, 2));
            assertTrue(calls.get(2).contains("amount=2500"));
            assertTrue(calls.get(2).contains("metadata[orderId]=" + order));
            assertEquals(List.of("GET /v1/payment_intents/pi_demo", "GET /v1/payment_intents/pi_demo"), calls.subList(3, calls.size()));
        } finally {
            server.stop(0);
        }
    }
}
