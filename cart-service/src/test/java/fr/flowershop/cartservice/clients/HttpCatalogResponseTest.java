package fr.flowershop.cartservice.clients;

import com.sun.net.httpserver.HttpServer;
import fr.flowershop.cartservice.configuration.CartHttpClientConfiguration;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

class HttpCatalogResponseTest {
    private static final UUID VARIANT = UUID.fromString("77777777-7777-4777-8777-777777777777");
    private static final UUID PRODUCT = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private HttpServer server;
    private HttpProductCatalogClient client;
    private final Map<String, String> responses = new HashMap<>();

    @BeforeEach
    void start() throws Exception {
        responses.put("", "{\"variantId\":\"" + VARIANT
                + "\",\"productId\":\"" + PRODUCT + "\",\"active\":true}");
        responses.put("/price", "{\"variantId\":\"" + VARIANT
                + "\",\"amountTtc\":12.50,\"currency\":\"EUR\"}");
        responses.put("/stock", "{\"variantId\":\"" + VARIANT
                + "\",\"quantity\":3,\"available\":true}");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/variants/" + VARIANT, exchange -> {
            assertEquals("Bearer test-token", exchange.getRequestHeaders().getFirst("Authorization"));
            String suffix = exchange.getRequestURI().getPath().substring(("/variants/" + VARIANT).length());
            byte[] body = responses.get(suffix).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(body.length == 0 ? 204 : 200, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        var manager = mock(OAuth2AuthorizedClientManager.class);
        var authorized = mock(OAuth2AuthorizedClient.class, RETURNS_DEEP_STUBS);
        when(authorized.getAccessToken().getTokenValue()).thenReturn("test-token");
        when(manager.authorize(any())).thenReturn(authorized);
        client = new HttpProductCatalogClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), manager,
                new CartHttpClientConfiguration().cartHttpRequestFactory(
                        Duration.ofSeconds(1), Duration.ofSeconds(3)));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void acceptsConsistentPriceAndStockForTheRequestedVariant() {
        var result = client.getVariant(VARIANT);
        assertEquals(PRODUCT, result.productId());
        assertEquals(new java.math.BigDecimal("12.50"), result.unitPrice());
        assertTrue(result.available());
    }

    @Test
    void rejectsEmptyMalformedAndIncompleteResponses() {
        for (String suffix : java.util.List.of("", "/price", "/stock")) {
            String original = responses.get(suffix);
            for (String bad : java.util.List.of("", "not-json", "{}")) {
                responses.put(suffix, bad);
                var error = assertThrows(ResponseStatusException.class, () -> client.getVariant(VARIANT));
                assertEquals(502, error.getStatusCode().value());
            }
            responses.put(suffix, original);
        }
    }

    @Test
    void rejectsDataFromAnotherVariantAndInconsistentAvailability() {
        for (String suffix : java.util.List.of("", "/price", "/stock")) {
            String original = responses.get(suffix);
            responses.put(suffix, original.replace(VARIANT.toString(), UUID.randomUUID().toString()));
            assertEquals(502, assertThrows(ResponseStatusException.class,
                    () -> client.getVariant(VARIANT)).getStatusCode().value());
            responses.put(suffix, original);
        }
        responses.put("/stock", responses.get("/stock").replace("\"quantity\":3", "\"quantity\":0"));
        assertEquals(502, assertThrows(ResponseStatusException.class,
                () -> client.getVariant(VARIANT)).getStatusCode().value());
    }
}
