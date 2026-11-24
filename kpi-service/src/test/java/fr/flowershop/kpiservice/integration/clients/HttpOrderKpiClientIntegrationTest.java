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

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}