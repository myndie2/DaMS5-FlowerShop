package fr.flowershop.orderservice.integration.observability;

import org.junit.jupiter.api.Tag;

import com.sun.net.httpserver.HttpServer;
import fr.flowershop.orderservice.clients.HttpCheckoutSources;
import fr.flowershop.orderservice.ports.CheckoutSources.Caller;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.datasource.hikari.maximum-pool-size=2", "management.tracing.sampling.probability=1.0"})
@AutoConfigureTracing
@Import(TracePropagationIntegrationTest.ProbeConfig.class)
@Tag("integration")
class TracePropagationIntegrationTest extends PostgresTestSupport {
    private static final UUID CART = UUID.randomUUID();
    private static final AtomicReference<String> OUTBOUND_TRACE = new AtomicReference<>();
    private static final AtomicReference<String> OUTBOUND_CORRELATION = new AtomicReference<>();
    private static final HttpServer REMOTE = remote();
    @LocalServerPort int port;

    private static HttpServer remote() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/carts/me", exchange -> {
                OUTBOUND_TRACE.set(exchange.getRequestHeaders().getFirst("traceparent"));
                OUTBOUND_CORRELATION.set(exchange.getRequestHeaders().getFirst("X-Correlation-ID"));
                String json = "{\"cartId\":\"" + CART + "\",\"version\":1,\"ownerSubject\":\"alice\",\"items\":[]}";
                byte[] body = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) { out.write(body); }
            });
            server.start();
            return server;
        } catch (Exception exception) { throw new IllegalStateException(exception); }
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) {
        registry.add("flowershop.orders.cart-base-url", () -> "http://127.0.0.1:" + REMOTE.getAddress().getPort());
    }

    @AfterAll static void stop() { REMOTE.stop(0); }

    @Test void forwardsGatewayTraceAndCorrelationToRemoteService() throws Exception {
        String traceId = "1234567890abcdef1234567890abcdef";
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/trace-probe"))
                .header("traceparent", "00-" + traceId + "-1234567890abcdef-01")
                .header("X-Correlation-ID", traceId).GET().build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertEquals(traceId, response.headers().firstValue("X-Correlation-ID").orElseThrow());
        assertEquals(traceId, OUTBOUND_CORRELATION.get());
        assertNotNull(OUTBOUND_TRACE.get());
        assertTrue(OUTBOUND_TRACE.get().startsWith("00-" + traceId + "-"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfig {
        @Bean @Order(-100)
        SecurityFilterChain probeSecurity(HttpSecurity http) throws Exception {
            return http.securityMatcher("/trace-probe").authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }
        @Bean ProbeController probeController(HttpCheckoutSources sources) { return new ProbeController(sources); }
    }

    @RestController
    static class ProbeController {
        private final HttpCheckoutSources sources;
        ProbeController(HttpCheckoutSources sources) { this.sources = sources; }
        @GetMapping("/trace-probe")
        String probe() {
            sources.cart(CART, new Caller("alice", "test-token"));
            return "ok";
        }
    }
}
