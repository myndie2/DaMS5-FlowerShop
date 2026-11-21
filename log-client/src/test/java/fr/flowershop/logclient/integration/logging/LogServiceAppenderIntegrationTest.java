package fr.flowershop.logclient.integration.logging;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogServiceAppender;
import fr.flowershop.logclient.LogSender;
import fr.flowershop.logclient.LogLevel;
import fr.flowershop.logclient.LogEvent;
import fr.flowershop.logclient.LogClientConfig;
import fr.flowershop.logclient.LogClient;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.JsonEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import ch.qos.logback.core.ConsoleAppender;
import com.google.gson.JsonParser;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.time.Instant;
import java.util.List;
import java.util.Map;


import static org.junit.jupiter.api.Assertions.*;

@EmbeddedKafka(
        partitions = 1,
        topics = "logs-appender-test"
)
@Tag("integration")
class LogServiceAppenderIntegrationTest {

    // Crée un producteur connecté au broker temporaire.
    private DefaultKafkaProducerFactory<Object, Object> producerFactory(
            EmbeddedKafkaBroker broker
    ) {
        Map<String, Object> properties = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                broker.getBrokersAsString(),

                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG,
                StringSerializer.class,

                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG,
                StringSerializer.class
        );

        return new DefaultKafkaProducerFactory<>(properties);
    }

    @Test
    void sendsLoggerEventWithServiceAndTraceId(
            EmbeddedKafkaBroker broker
    ) throws Exception {
        var factory = producerFactory(broker);

        Map<String, Object> consumerProperties = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                broker.getBrokersAsString(),

                ConsumerConfig.GROUP_ID_CONFIG,
                "appender-test-" + UUID.randomUUID(),

                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,
                false,

                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest"
        );

        LoggerContext context = new LoggerContext();
        LogbackMDCAdapter mdc = new LogbackMDCAdapter();
        context.setMDCAdapter(mdc);

        try (var consumer = new KafkaConsumer<String, String>(
                consumerProperties,
                new StringDeserializer(),
                new StringDeserializer()
        )) {
            consumer.subscribe(List.of("logs-appender-test"));

            var template = new KafkaTemplate<Object, Object>(factory);
            LogSender sender = new LogSender(template, "logs-appender-test");

            LogClientConfig config = new LogClientConfig(
                    10, 5, Duration.ofMillis(100)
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
                mdc.put("traceId", traceId);

                logger.info("Product {} viewed", "Rose");

                // Attend le message publié dans Kafka.
                var received = KafkaTestUtils.getSingleRecord(
                        consumer,
                        "logs-appender-test",
                        Duration.ofSeconds(15)
                );

                var log = JsonParser.parseString(received.value()).getAsJsonObject();

                assertEquals("Product Rose viewed", log.get("message").getAsString());
                assertEquals("product-service", log.get("service").getAsString());
                assertEquals("test", log.get("environment").getAsString());
                assertEquals("INFO", log.get("level").getAsString());
                assertEquals(traceId, log.get("trace_id").getAsString());

                assertDoesNotThrow(() ->
                        UUID.fromString(log.get("id").getAsString())
                );

                assertEquals(
                        log.get("id").getAsString(),
                        received.key()
                );
            }
        } finally {
            context.stop();
            factory.destroy();
        }
    }

    @Test
    void keepsConsoleLogWhenSendingQueueIsFull(
            EmbeddedKafkaBroker broker
    ) {
        LoggerContext context = new LoggerContext();
        context.setMDCAdapter(new LogbackMDCAdapter());

        ByteArrayOutputStream consoleOutput = new ByteArrayOutputStream();

        var factory = producerFactory(broker);
        var template = new KafkaTemplate<Object, Object>(factory);

        LogSender sender = new LogSender(template, "logs-appender-test");

        // Une seule place ; aucun envoi pendant le test.
        LogClientConfig config = new LogClientConfig(
                1, 1, Duration.ofHours(1)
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
            factory.destroy();
        }
    }
}