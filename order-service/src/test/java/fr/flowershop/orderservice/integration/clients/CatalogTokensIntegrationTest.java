package fr.flowershop.orderservice.integration.clients;

import fr.flowershop.orderservice.clients.CatalogTokens;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Tag("integration")
class CatalogTokensIntegrationTest {
    @Test void obtainsAndReusesClientCredentialsWithReservationScope() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", exchange -> {
            requests.incrementAndGet();
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] data = "{\"access_token\":\"test-access-token\",\"token_type\":\"Bearer\",\"expires_in\":3600}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, data.length);
            try (var output = exchange.getResponseBody()) { output.write(data); }
        });
        server.start();
        try {
            CatalogTokens tokens = new CatalogTokens("http://127.0.0.1:" + server.getAddress().getPort() + "/token",
                    "order-service", "test-only", "product-service:reserve");
            assertEquals("test-access-token", tokens.get(new SimpleClientHttpRequestFactory()));
            assertEquals("test-access-token", tokens.get(new SimpleClientHttpRequestFactory()));
            assertEquals(1, requests.get());
            assertTrue(body.get().contains("grant_type=client_credentials"));
            assertTrue(body.get().contains("scope=product-service%3Areserve"));
        } finally {
            server.stop(0);
        }
    }
}
