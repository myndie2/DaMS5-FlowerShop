package fr.flowershop.orderservice.integration.clients;

import fr.flowershop.orderservice.clients.HttpStockReservation;
import fr.flowershop.orderservice.clients.CatalogTokens;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import fr.flowershop.orderservice.ports.StockReservationPort;
import fr.flowershop.orderservice.ports.StockReservationRejected;
import io.micrometer.observation.ObservationRegistry;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.ClientHttpRequestFactory;

@Tag("integration")
class HttpStockReservationIntegrationTest {
    private static final UUID ORDER = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID VARIANT = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Instant EXPIRY = Instant.parse("2026-11-21T12:30:00Z");
    private final AtomicReference<String> received = new AtomicReference<>();
    private final AtomicReference<String> reply = new AtomicReference<>();
    private final AtomicReference<Integer> status = new AtomicReference<>(200);
    private HttpServer server;
    private HttpStockReservation adapter;

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/stock-reservations/" + ORDER + "/reconcile", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.set(exchange.getRequestMethod() + " " + exchange.getRequestHeaders().getFirst("Authorization") + " " + body);
            byte[] data = reply.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), data.length);
            try (var out = exchange.getResponseBody()) { out.write(data); }
        });
        server.start();
        var tokens = new CatalogTokens("", "", "") {
            @Override public synchronized String get(ClientHttpRequestFactory factory) { return "example-token"; }
        };
        adapter = new HttpStockReservation("http://127.0.0.1:" + server.getAddress().getPort(),
                tokens, ObservationRegistry.NOOP);
    }

    @AfterEach void stop() { server.stop(0); }

    private StockReservationPort.Command command(StockReservationPort.Target target) {
        return new StockReservationPort.Command(ORDER, 3, target,
                List.of(new StockReservationPort.Line(VARIANT, 2)), EXPIRY);
    }

    private String response(String target, String state, String result) {
        return "{\"orderId\":\"" + ORDER + "\",\"generation\":3,\"target\":\"" + target
                + "\",\"status\":\"" + state + "\",\"result\":\"" + result
                + "\",\"expiresAt\":\"" + EXPIRY + "\",\"code\":null}";
    }

    @Test void sendsCommandWithDedicatedBearerAndAcceptsConfirmedReservation() {
        reply.set(response("RESERVED", "RESERVED", "APPLIED"));
        assertEquals(StockReservationPort.Result.APPLIED, adapter.reconcile(command(StockReservationPort.Target.RESERVED)));
        assertTrue(received.get().startsWith("PUT Bearer example-token "));
        assertTrue(received.get().contains("\"generation\":3"));
        assertTrue(received.get().contains("\"variantId\":\"" + VARIANT + "\""));
    }

    @Test void distinguishesBusinessConflictsFromTechnicalFailures() {
        status.set(409);
        reply.set(response("RESERVED", "REJECTED", "INSUFFICIENT_STOCK"));
        assertEquals(StockReservationPort.Result.INSUFFICIENT_STOCK,
                adapter.reconcile(command(StockReservationPort.Target.RESERVED)));
        reply.set(response("CONFIRMED", "EXPIRED", "REJECTED")
                .replace("\"code\":null", "\"code\":\"RESERVATION_EXPIRED\""));
        StockReservationRejected rejected = assertThrows(StockReservationRejected.class,
                () -> adapter.reconcile(command(StockReservationPort.Target.CONFIRMED)));
        assertEquals("RESERVATION_EXPIRED", rejected.code());
        status.set(401);
        assertThrows(RuntimeException.class, () -> adapter.reconcile(command(StockReservationPort.Target.RESERVED)));
        status.set(503);
        assertThrows(RuntimeException.class, () -> adapter.reconcile(command(StockReservationPort.Target.RESERVED)));
    }

    @Test void neverAcceptsWrongOrInconsistentResponse() {
        reply.set(response("RESERVED", "RELEASED", "APPLIED"));
        assertThrows(IllegalStateException.class, () -> adapter.reconcile(command(StockReservationPort.Target.RESERVED)));
        reply.set(response("RESERVED", "RESERVED", "APPLIED").replace(ORDER.toString(), VARIANT.toString()));
        assertThrows(IllegalStateException.class, () -> adapter.reconcile(command(StockReservationPort.Target.RESERVED)));
    }
}
