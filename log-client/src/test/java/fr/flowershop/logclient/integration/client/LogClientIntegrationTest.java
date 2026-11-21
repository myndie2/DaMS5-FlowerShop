package fr.flowershop.logclient.integration.client;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogSender;
import fr.flowershop.logclient.LogLevel;
import fr.flowershop.logclient.LogEvent;
import fr.flowershop.logclient.LogClientConfig;
import fr.flowershop.logclient.LogClient;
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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EmbeddedKafka(
        partitions = 1,
        topics = "logs-client-test"
)
@Tag("integration")
class LogClientIntegrationTest {

    @Test
    void sendsQueuedLogInBackground(EmbeddedKafkaBroker broker)
            throws Exception {

        Map<String, Object> producerProperties = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                broker.getBrokersAsString(),

                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG,
                StringSerializer.class,

                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG,
                StringSerializer.class
        );

        var producerFactory =
                new DefaultKafkaProducerFactory<Object, Object>(
                        producerProperties
                );

        Map<String, Object> consumerProperties = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                broker.getBrokersAsString(),

                ConsumerConfig.GROUP_ID_CONFIG,
                "client-test-" + UUID.randomUUID(),

                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,
                false,

                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest"
        );

        try (var consumer = new KafkaConsumer<String, String>(
                consumerProperties,
                new StringDeserializer(),
                new StringDeserializer()
        )) {
            consumer.subscribe(List.of("logs-client-test"));

            var template =
                    new KafkaTemplate<Object, Object>(producerFactory);

            LogSender sender = new LogSender(
                    template,
                    "logs-client-test"
            );

            LogClientConfig config = new LogClientConfig(
                    10,
                    5,
                    Duration.ofMillis(100)
            );

            UUID id = UUID.randomUUID();

            LogEvent event = new LogEvent(
                    id,
                    Instant.parse("2026-10-19T09:00:00Z"),
                    "product-service",
                    LogLevel.INFO,
                    "Background send test",
                    "test",
                    null
            );

            try (LogClient client = new LogClient(config, sender)) {
                // Ajoute le log sans appeler directement le sender.
                assertTrue(client.addLog(event));

                // Attend le message publié par le thread d'envoi.
                var received = KafkaTestUtils.getSingleRecord(
                        consumer,
                        "logs-client-test",
                        Duration.ofSeconds(15)
                );

                assertEquals(id.toString(), received.key());

                var json = JsonParser.parseString(
                        received.value()
                ).getAsJsonObject();

                assertEquals(id.toString(), json.get("id").getAsString());

                assertEquals("Background send test", json.get("message").getAsString());
            }
        } finally {
            producerFactory.destroy();
        }
    }
}