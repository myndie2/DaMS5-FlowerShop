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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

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

            LogClientConfig config = new LogClientConfig(10, 5, Duration.ofMillis(100),3, Duration.ofMillis(100));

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

    @Test
    void retriesTemporaryFailureWithSameLogs() throws Exception {
        List<String> receivedBodies = new CopyOnWriteArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        CountDownLatch successfulRequest = new CountDownLatch(1);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/logs/batch", exchange -> {
            try {
                receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));

                int attempt = attempts.incrementAndGet();
                int status = attempt == 1 ? 503 : 200;

                exchange.sendResponseHeaders(status, -1);

                if (status == 200) {
                    successfulRequest.countDown();
                }
            } finally {
                exchange.close();
            }
        });

        server.start();

        try {
            URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/logs/batch");

            LogSender sender = new LogSender(
                    url,
                    Duration.ofSeconds(2),
                    Duration.ofSeconds(2)
            );

            LogClientConfig config = new LogClientConfig(
                    10,
                    5,
                    Duration.ofMillis(100),
                    3,
                    Duration.ofMillis(100)
            );

            LogEvent event = new LogEvent(
                    UUID.randomUUID(),
                    Instant.parse("2026-10-13T09:00:00Z"),
                    "product-service",
                    LogLevel.INFO,
                    "Retry test",
                    "test",
                    null
            );

            try (LogClient client = new LogClient(config, sender)) {
                assertTrue(client.addLog(event));

                assertTrue(
                        successfulRequest.await(5, TimeUnit.SECONDS),
                        "The batch should be retried after HTTP 503"
                );

                assertEquals(2, attempts.get());
                assertEquals(2, receivedBodies.size());

                // Le renvoi conserve tout le contenu, dont l'identifiant.
                assertEquals(receivedBodies.get(0), receivedBodies.get(1));
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void stopsAfterMaximumAttempts() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        CountDownLatch threeAttempts = new CountDownLatch(3);
        CountDownLatch extraAttempt = new CountDownLatch(1);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/logs/batch", exchange -> {
            try {
                exchange.getRequestBody().readAllBytes();
                int count = attempts.incrementAndGet();

                // La panne persiste à chaque tentative.
                exchange.sendResponseHeaders(503, -1);
                threeAttempts.countDown();

                if (count > 3) {
                    extraAttempt.countDown();
                }
            } finally {
                exchange.close();
            }
        });

        server.start();

        try {
            URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/logs/batch");

            LogSender sender = new LogSender(
                    url,
                    Duration.ofSeconds(2),
                    Duration.ofSeconds(2)
            );

            LogClientConfig config = new LogClientConfig(
                    10,
                    5,
                    Duration.ofMillis(100),
                    3,
                    Duration.ofMillis(100)
            );

            LogEvent event = new LogEvent(
                    UUID.randomUUID(),
                    Instant.parse("2026-10-13T09:00:00Z"),
                    "product-service",
                    LogLevel.ERROR,
                    "Persistent outage test",
                    "test",
                    null
            );

            try (LogClient client = new LogClient(config, sender)) {
                assertTrue(client.addLog(event));

                assertTrue(
                        threeAttempts.await(5, TimeUnit.SECONDS),
                        "Three attempts should be made"
                );

                assertFalse(
                        extraAttempt.await(1, TimeUnit.SECONDS),
                        "No fourth attempt should be made"
                );

                assertEquals(3, attempts.get());
            }
        } finally {
            server.stop(0);
        }
    }
}