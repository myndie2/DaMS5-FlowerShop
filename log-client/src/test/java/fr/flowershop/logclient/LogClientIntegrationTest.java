package fr.flowershop.logclient;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class LogClientIntegrationTest {

    @Test
    void sendsQueuedLogInBackground() throws Exception {
        CountDownLatch received = new CountDownLatch(1);
        AtomicReference<String> receivedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/logs/batch", exchange -> {
            try {
                receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(200, -1);
                received.countDown();
            } finally {
                exchange.close();
            }
        });

        server.start();

        try {
            URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/logs/batch");

            LogSender sender = new LogSender(url, Duration.ofSeconds(2), Duration.ofSeconds(2));

            LogClientConfig config = new LogClientConfig(10, 5, Duration.ofMillis(100));

            UUID id = UUID.randomUUID();
            LogEvent event = new LogEvent(
                    id,
                    Instant.parse("2026-10-13T09:00:00Z"),
                    "product-service",
                    LogLevel.INFO,
                    "Background send test",
                    "test",
                    null
            );

            try (LogClient client = new LogClient(config, sender)) {
                assertTrue(client.addLog(event));

                assertTrue(
                        received.await(5, TimeUnit.SECONDS),
                        "The server should receive the queued log"
                );

                var batch = JsonParser.parseString(receivedBody.get()).getAsJsonArray();

                assertEquals(1, batch.size());
                assertEquals(
                        id.toString(),
                        batch.get(0).getAsJsonObject()
                                .get("id").getAsString()
                );
            }
        } finally {
            server.stop(0);
        }
    }
}