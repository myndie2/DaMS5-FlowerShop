package fr.flowershop.logclient;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class LogSenderIntegrationTest {

    @Test
    void sendsBatchAsJson() throws Exception {
        AtomicReference<String> receivedMethod = new AtomicReference<>();
        AtomicReference<String> receivedContentType = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();

        // Le port 0 laisse le système choisir un port disponible.
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/logs/batch", exchange -> {
            try {
                receivedMethod.set(exchange.getRequestMethod());
                receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(200, -1);
            } finally {
                exchange.close();
            }
        });

        server.start();

        try {
            URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/logs/batch");

            LogSender sender = new LogSender(url, Duration.ofSeconds(2), Duration.ofSeconds(2));

            UUID id = UUID.randomUUID();
            LogEvent event = new LogEvent(
                    id,
                    Instant.parse("2026-10-13T09:00:00Z"),
                    "product-service",
                    LogLevel.INFO,
                    "Catalog viewed",
                    "test",
                    null
            );

            int status = sender.sendBatch(List.of(event));

            assertEquals(200, status);
            assertEquals("POST", receivedMethod.get());
            assertEquals("application/json", receivedContentType.get());

            var batch = JsonParser.parseString(receivedBody.get()).getAsJsonArray();

            assertEquals(1, batch.size());
            assertEquals(id.toString(), batch.get(0).getAsJsonObject().get("id").getAsString());

        } finally {
            // Arrête le serveur, même si le test échoue.
            server.stop(0);
        }
    }
}