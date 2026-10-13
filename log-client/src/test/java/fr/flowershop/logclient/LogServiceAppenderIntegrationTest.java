package fr.flowershop.logclient;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import ch.qos.logback.classic.encoder.JsonEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import java.io.ByteArrayOutputStream;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class LogServiceAppenderIntegrationTest {

    @Test
    void sendsLoggerEventWithServiceAndTraceId() throws Exception {
        AtomicReference<String> receivedBody = new AtomicReference<>();
        CountDownLatch received = new CountDownLatch(1);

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

        LoggerContext context = new LoggerContext();
        LogbackMDCAdapter mdc = new LogbackMDCAdapter();
        context.setMDCAdapter(mdc);

        server.start();

        try {
            URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/logs/batch");

            LogSender sender = new LogSender(
                    url,
                    Duration.ofSeconds(2),
                    Duration.ofSeconds(2)
            );

            LogClientConfig config = new LogClientConfig(
                    10, 5, Duration.ofMillis(100),
                    3, Duration.ofMillis(100)
            );

            try (LogClient client = new LogClient(config, sender)) {
                LogServiceAppender appender = new LogServiceAppender(client, "product-service", "test");
                appender.setContext(context);
                appender.start();

                var logger = context.getLogger("appender-test");
                logger.setAdditive(false);
                logger.setLevel(Level.INFO);
                logger.addAppender(appender);

                String traceId = "0123456789abcdef0123456789abcdef";
                mdc.put("trace_id", traceId);

                logger.info("Product {} viewed", "Rose");

                assertTrue(received.await(5, TimeUnit.SECONDS));

                var batch = JsonParser.parseString(receivedBody.get()).getAsJsonArray();
                assertEquals(1, batch.size());

                var log = batch.get(0).getAsJsonObject();

                assertEquals("Product Rose viewed", log.get("message").getAsString());
                assertEquals("product-service", log.get("service").getAsString());
                assertEquals("test", log.get("environment").getAsString());
                assertEquals("INFO", log.get("level").getAsString());
                assertEquals(traceId, log.get("trace_id").getAsString());

                assertDoesNotThrow(() ->
                        UUID.fromString(log.get("id").getAsString())
                );
            }
        } finally {
            context.stop();
            server.stop(0);
        }
    }

    @Test
    void keepsConsoleLogWhenSendingQueueIsFull() {
        LoggerContext context = new LoggerContext();
        context.setMDCAdapter(new LogbackMDCAdapter());

        ByteArrayOutputStream consoleOutput = new ByteArrayOutputStream();

        LogSender sender = new LogSender(
                URI.create("http://127.0.0.1:8080/logs/batch"),
                Duration.ofSeconds(2),
                Duration.ofSeconds(2)
        );

        // Une seule place ; aucun envoi pendant le test.
        LogClientConfig config = new LogClientConfig(
                1, 1, Duration.ofHours(1),
                3, Duration.ofSeconds(1)
        );

        try (LogClient client = new LogClient(config, sender)) {
            // Remplit la file avant de produire le log testé.
            LogEvent existingLog = new LogEvent(
                    UUID.randomUUID(),
                    Instant.parse("2026-10-13T09:00:00Z"),
                    "product-service",
                    LogLevel.INFO,
                    "Already queued",
                    "test",
                    null
            );

            assertTrue(client.addLog(existingLog));
            assertFalse(client.addLog(existingLog));

            // Configure une sortie console JSON.
            JsonEncoder encoder = new JsonEncoder();
            encoder.setContext(context);
            encoder.start();

            ConsoleAppender<ILoggingEvent> console = new ConsoleAppender<>();
            console.setContext(context);
            console.setName("TEST_CONSOLE");
            console.setEncoder(encoder);
            console.start();

            // Capture la sortie de cet appender sans remplacer System.out.
            console.setOutputStream(consoleOutput);

            LogServiceAppender sendingAppender = new LogServiceAppender(client, "product-service", "test");
            sendingAppender.setContext(context);
            sendingAppender.start();

            var logger = context.getLogger("console-test");
            logger.setAdditive(false);
            logger.setLevel(Level.INFO);
            logger.addAppender(console);
            logger.addAppender(sendingAppender);

            // L'envoi est refusé, mais la console doit conserver ce message.
            logger.info("Log preserved on console");

            String output = consoleOutput.toString(StandardCharsets.UTF_8);
            var json = JsonParser.parseString(output.trim()).getAsJsonObject();

            assertEquals("Log preserved on console", json.get("message").getAsString());
            assertEquals("INFO", json.get("level").getAsString());

            // La file reste pleine : le log console ne l'a pas remplacée.
            assertFalse(client.addLog(existingLog));
        } finally {
            context.stop();
        }
    }
}