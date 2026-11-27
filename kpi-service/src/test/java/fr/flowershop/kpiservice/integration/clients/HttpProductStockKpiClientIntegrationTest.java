package fr.flowershop.kpiservice.integration.clients;

import com.sun.net.httpserver.HttpServer;
import fr.flowershop.kpiservice.clients.HttpProductStockKpiClient;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HttpProductStockKpiClientIntegrationTest {

    @Test
    void distinguishesZeroStockFromUninitializedStock() throws IOException {
        UUID productId = new UUID(0, 1);
        String expectedPath = "/products/" + productId + "/variants/stocks";
        var authorization = new AtomicReference<String>();

        var manager = mock(OAuth2AuthorizedClientManager.class);
        var authorizedClient = mock(OAuth2AuthorizedClient.class);
        var token = mock(OAuth2AccessToken.class);
        when(manager.authorize(argThat(request ->
                "product-kpi".equals(request.getClientRegistrationId()))))
                .thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(token);
        when(token.getTokenValue()).thenReturn("test-token");

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext(expectedPath, exchange -> {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] body = """
                        [
                          {
                            "variantId": "00000000-0000-0000-0000-000000000011",
                            "sku": "ROSE-12",
                            "active": true,
                            "initialized": true,
                            "quantity": 0,
                            "available": false
                          },
                          {
                            "variantId": "00000000-0000-0000-0000-000000000012",
                            "sku": "ROSE-24",
                            "active": true,
                            "initialized": false,
                            "quantity": null,
                            "available": false
                          }
                        ]
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();

            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            var client = new HttpProductStockKpiClient(RestClient.builder(), manager, baseUrl);
            var stocks = client.findVariantStocks(productId);

            assertEquals("Bearer test-token", authorization.get());
            assertEquals(2, stocks.size());

            assertTrue(stocks.getFirst().initialized());
            assertEquals(Integer.valueOf(0), stocks.getFirst().quantity());
            assertFalse(stocks.getFirst().available());

            assertFalse(stocks.getLast().initialized());
            assertNull(stocks.getLast().quantity());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void readsPublicCatalogPageIncludingOutOfStockProducts() throws IOException {
        var query = new AtomicReference<String>();
        var manager = mock(OAuth2AuthorizedClientManager.class);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        try {
            server.createContext("/products", exchange -> {
                query.set(exchange.getRequestURI().getQuery());
                byte[] body = """
                    {
                      "products": [{
                        "productId": "00000000-0000-0000-0000-000000000001",
                        "name": "Bouquet de roses"
                      }],
                      "page": 1,
                      "size": 20,
                      "totalElements": 21,
                      "totalPages": 2
                    }
                    """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();

            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            var client = new HttpProductStockKpiClient(RestClient.builder(), manager, baseUrl);

            var page = client.findPublicProducts(1);

            assertTrue(query.get().contains("page=1"));
            assertTrue(query.get().contains("size=20"));
            assertTrue(query.get().contains("inStock=false"));
            assertEquals(2, page.totalPages());
            assertEquals(1, page.products().size());
            assertEquals(new UUID(0, 1), page.products().getFirst().productId());
        } finally {
            server.stop(0);
        }
    }
}