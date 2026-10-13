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
}