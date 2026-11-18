package fr.flowershop.cartservice.clients;

import com.sun.net.httpserver.HttpServer;
import fr.flowershop.cartservice.configuration.CartHttpClientConfiguration;
import java.time.Duration;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpPromotionClientTest {

    private HttpServer server;
    private String requestBody;
    private String authorization;
    private OAuth2AuthorizedClientManager manager;

    @BeforeEach
    void startServer() throws IOException {
        manager = mock(OAuth2AuthorizedClientManager.class);
        var authorized = mock(OAuth2AuthorizedClient.class, RETURNS_DEEP_STUBS);
        when(authorized.getAccessToken().getTokenValue()).thenReturn("promotion-test-token");
        when(manager.authorize(any())).thenReturn(authorized);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/promotions/validate", exchange -> {
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            requestBody = new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);
            byte[] response = """
                    {"code":"SPRING","eligible":true,"subtotal":25.00,
                    "discountAmount":5.00,"total":20.00}
                    """.replace("\n", "").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set(
                    "Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsCodeAndServerCalculatedItems() {
        HttpPromotionClient client = new HttpPromotionClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                manager,
                new CartHttpClientConfiguration().cartHttpRequestFactory(
                        Duration.ofSeconds(1), Duration.ofSeconds(3)));

        PromotionClient.Discount discount = client.validate(
                "spring",
                List.of(new PromotionClient.DiscountItem(
                        UUID.fromString("22222222-2222-4222-8222-222222222222"),
                        new java.math.BigDecimal("12.50"),
                        2)));

        assertEquals("Bearer promotion-test-token", authorization);
        assertEquals("SPRING", discount.code());
        assertEquals(new java.math.BigDecimal("5.00"), discount.discountAmount());
        assertTrue(requestBody.contains("\"quantity\":2"));
        assertTrue(requestBody.contains("\"unitPrice\":12.50"));
    }

    @Test
    void rejectsEmptyMalformedAndInconsistentPromotionResponses() {
        server.removeContext("/promotions/validate");
        java.util.concurrent.atomic.AtomicReference<String> responseBody =
                new java.util.concurrent.atomic.AtomicReference<>();
        server.createContext("/promotions/validate", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] body = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(body.length == 0 ? 204 : 200, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        var client = new HttpPromotionClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                manager,
                new CartHttpClientConfiguration().cartHttpRequestFactory(
                        Duration.ofSeconds(1), Duration.ofSeconds(3)));
        String valid = "{\"code\":\"SPRING\",\"eligible\":true,\"subtotal\":25.00,"
                + "\"discountAmount\":5.00,\"total\":20.00}";
        var items = List.of(new PromotionClient.DiscountItem(UUID.randomUUID(),
                new java.math.BigDecimal("12.50"), 2));
        for (String bad : List.of("", "not-json", "{}", valid.replace("SPRING", "OTHER"),
                valid.replace("25.00", "26.00"), valid.replace("5.00,", "-5.00,"),
                valid.replace("5.00,", "30.00,"), valid.replace("20.00", "21.00"),
                valid.replace("true", "false"))) {
            responseBody.set(bad);
            var error = assertThrows(ResponseStatusException.class,
                    () -> client.validate("SPRING", items));
            assertEquals(502, error.getStatusCode().value());
        }
    }

    @Test
    void missingAuthorizedClientFailsClosed() {
        when(manager.authorize(any())).thenReturn(null);
        var client = new HttpPromotionClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), manager,
                new CartHttpClientConfiguration().cartHttpRequestFactory(
                        Duration.ofSeconds(1), Duration.ofSeconds(3)));
        var error = assertThrows(ResponseStatusException.class,
                () -> client.validate("SPRING", List.of()));
        assertEquals(503, error.getStatusCode().value());
        org.junit.jupiter.api.Assertions.assertNull(requestBody);
    }

    @Test
    void mapsPromotionNotFoundToNotFound() throws IOException {
        server.removeContext("/promotions/validate");
        server.createContext("/promotions/validate", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        HttpPromotionClient client = new HttpPromotionClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                manager,
                new CartHttpClientConfiguration().cartHttpRequestFactory(
                        Duration.ofSeconds(1), Duration.ofSeconds(3)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> client.validate("missing", List.of()));

        assertEquals(404, exception.getStatusCode().value());
    }

    @Test
    void mapsPromotionServerErrorToBadGateway() throws IOException {
        server.removeContext("/promotions/validate");
        server.createContext("/promotions/validate", exchange -> {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        HttpPromotionClient client = new HttpPromotionClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                manager,
                new CartHttpClientConfiguration().cartHttpRequestFactory(
                        Duration.ofSeconds(1), Duration.ofSeconds(3)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> client.validate("broken", List.of()));

        assertEquals(502, exception.getStatusCode().value());
    }
}
