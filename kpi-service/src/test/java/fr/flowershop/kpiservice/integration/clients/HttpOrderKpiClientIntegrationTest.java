package fr.flowershop.kpiservice.integration.clients;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.flowershop.kpiservice.clients.HttpOrderKpiClient;
import fr.flowershop.kpiservice.configuration.DownstreamClientConfiguration;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpOrderKpiClientIntegrationTest {

    private static final Instant FROM = Instant.parse("2026-11-23T23:00:00Z");
    private static final Instant BEFORE = Instant.parse("2026-11-24T23:00:00Z");

    private HttpServer server;
    private HttpOrderKpiClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", exchange -> sendJson(exchange, 200, """
                {"access_token":"test-token","token_type":"Bearer","expires_in":300}
                """));
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        var registration = ClientRegistration.withRegistrationId("order-kpi")
                .clientId("kpi-service")
                .clientSecret("test-secret")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri(baseUrl + "/token")
                .build();

        var registrations = new InMemoryClientRegistrationRepository(registration);
        var authorizedClients = new InMemoryOAuth2AuthorizedClientService(registrations);
        var manager = new DownstreamClientConfiguration()
                .downstreamAuthorizedClientManager(registrations, authorizedClients);

        client = new HttpOrderKpiClient(RestClient.builder(), manager, baseUrl);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void returnsZeroAndSendsTheTokenAndFilters() {
        var authorization = new AtomicReference<String>();
        var query = new AtomicReference<String>();

        server.createContext("/admin/orders", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            query.set(exchange.getRequestURI().getQuery());
            sendJson(exchange, 200, """
                    {"content":[],"page":0,"size":1,"totalElements":0,"totalPages":0}
                    """);
        });

        assertEquals(0L, client.countOrders(FROM, BEFORE, "PAID"));
        assertEquals("Bearer test-token", authorization.get());
        assertTrue(query.get().contains("createdFrom=" + FROM));
        assertTrue(query.get().contains("createdBefore=" + BEFORE));
        assertTrue(query.get().contains("size=1"));
        assertTrue(query.get().contains("status=PAID"));
    }

    @Test
    void propagatesForbiddenResponse() {
        server.createContext("/admin/orders", exchange -> sendJson(exchange, 403, "{}"));

        assertThrows(HttpClientErrorException.Forbidden.class,
                () -> client.countOrders(FROM, BEFORE, null));
    }

    @Test
    void readsTheRequestedPageOfPaidOrders() {
        var query = new AtomicReference<String>();
        var authorization = new AtomicReference<String>();

        server.createContext("/admin/orders", exchange -> {
            query.set(exchange.getRequestURI().getQuery());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            sendJson(exchange, 200, """
                {
                  "content": [{
                    "id": "6f35a66b-be84-4fd8-baa2-6eb920065189",
                    "createdAt": "2026-11-24T10:00:00Z",
                    "currency": "EUR",
                    "itemsTotalCents": 3000,
                    "shippingCents": 500,
                    "totalCents": 3500
                  }],
                  "page": 1,
                  "size": 100,
                  "totalElements": 101,
                  "totalPages": 2
                }
                """);
        });

        var page = client.findPaidOrders(FROM, BEFORE, 1);

        assertEquals("Bearer test-token", authorization.get());
        assertTrue(query.get().contains("status=PAID"));
        assertTrue(query.get().contains("createdFrom=" + FROM));
        assertTrue(query.get().contains("createdBefore=" + BEFORE));
        assertTrue(query.get().contains("sort=createdAt,asc"));
        assertTrue(query.get().contains("page=1"));
        assertTrue(query.get().contains("size=100"));

        assertEquals(2, page.totalPages());
        assertEquals(1, page.content().size());
        assertEquals("EUR", page.content().getFirst().currency());
        assertEquals(3000L, page.content().getFirst().itemsTotalCents());
    }

    @Test
    void readsSalesLinesFromTheRequestedOrder() {
        UUID orderId = UUID.fromString("6f35a66b-be84-4fd8-baa2-6eb920065189");
        var path = new AtomicReference<String>();
        var authorization = new AtomicReference<String>();

        server.createContext("/admin/orders/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));

            sendJson(exchange, 200, """
                {
                  "status": "PAID",
                  "items": [{
                    "productId": "11111111-1111-1111-1111-111111111111",
                    "variantId": "22222222-2222-2222-2222-222222222222",
                    "sku": "ROSE-12",
                    "label": "Bouquet de 12 roses",
                    "quantity": 3,
                    "totalCents": 9000
                  }]
                }
                """);
        });

        var detail = client.findOrderSalesDetail(orderId);

        assertEquals("/admin/orders/" + orderId, path.get());
        assertEquals("Bearer test-token", authorization.get());
        assertEquals("PAID", detail.status());
        assertEquals(1, detail.items().size());

        var line = detail.items().getFirst();
        assertEquals(UUID.fromString("11111111-1111-1111-1111-111111111111"), line.productId());
        assertEquals(UUID.fromString("22222222-2222-2222-2222-222222222222"), line.variantId());
        assertEquals("ROSE-12", line.sku());
        assertEquals("Bouquet de 12 roses", line.label());
        assertEquals(3, line.quantity());
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}