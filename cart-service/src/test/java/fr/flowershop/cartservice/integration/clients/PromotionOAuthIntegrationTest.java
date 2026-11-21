package fr.flowershop.cartservice.integration.clients;

import org.junit.jupiter.api.Tag;
import fr.flowershop.cartservice.clients.PromotionClient;
import fr.flowershop.cartservice.clients.HttpPromotionClient;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.cartservice.configuration.CartHttpClientConfiguration;
import fr.flowershop.cartservice.configuration.DownstreamClientConfiguration;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class PromotionOAuthIntegrationTest {
    private HttpServer server;
    private OAuth2AuthorizedClientManager manager;
    private HttpPromotionClient client;
    private final Map<String, Integer> scopes = new ConcurrentHashMap<>();
    private final AtomicBoolean rejectToken = new AtomicBoolean();
    private final AtomicInteger promotionCalls = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", exchange -> {
            String form = URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            String scope = form.contains("scope=promotion-service:validate")
                    ? "promotion-service:validate" : "product-service:read";
            scopes.merge(scope, 1, Integer::sum);
            String body = rejectToken.get() ? "{\"error\":\"invalid_client\"}"
                    : "{\"access_token\":\"" + scope
                    + "\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"scope\":\"" + scope + "\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(rejectToken.get() ? 401 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.createContext("/promotions/validate", exchange -> {
            promotionCalls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            boolean authorized = "Bearer promotion-service:validate"
                    .equals(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = """
                    {"code":"SPRING","eligible":true,"subtotal":25.00,"discountAmount":5.00,"total":20.00}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(authorized ? 200 : 401, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        var config = new DownstreamClientConfiguration();
        var requests = new CartHttpClientConfiguration().cartHttpRequestFactory(
                Duration.ofSeconds(1), Duration.ofSeconds(3));
        var registrations = config.downstreamClientRegistrations(
                "cart-service", "disposable-test-secret", url + "/token");
        manager = config.downstreamAuthorizedClientManager(registrations,
                config.downstreamAuthorizedClientService(registrations), requests);
        client = new HttpPromotionClient(url, manager, requests);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void cachesPromotionTokenSeparatelyFromProductAndSendsBearer() {
        var items = List.of(new PromotionClient.DiscountItem(UUID.randomUUID(),
                new BigDecimal("12.50"), 2));
        var product = manager.authorize(OAuth2AuthorizeRequest
                .withClientRegistrationId("product-service").principal("cart-service").build());
        assertNotNull(product);
        assertEquals("product-service:read", product.getAccessToken().getTokenValue());
        assertEquals(new BigDecimal("20.00"), client.validate("SPRING", items).total());
        assertEquals(new BigDecimal("20.00"), client.validate("SPRING", items).total());
        assertEquals(1, scopes.get("product-service:read"));
        assertEquals(1, scopes.get("promotion-service:validate"));
        assertEquals(2, promotionCalls.get());
    }

    @Test
    void rejectedCredentialsFailClosedWithoutCallingPromotion() {
        rejectToken.set(true);
        var error = assertThrows(ResponseStatusException.class,
                () -> client.validate("SPRING", List.of()));
        assertEquals(503, error.getStatusCode().value());
        assertEquals(0, promotionCalls.get());
    }
}
