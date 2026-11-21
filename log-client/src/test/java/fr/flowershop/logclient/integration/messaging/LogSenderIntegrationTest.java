package fr.flowershop.logclient.integration.messaging;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogSender;
import fr.flowershop.logclient.LogLevel;
import fr.flowershop.logclient.LogEvent;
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
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EmbeddedKafka(
        partitions = 1,
        topics = "logs-sender-test"
)
@Tag("integration")
class LogSenderIntegrationTest {

    @Test
    void sendsLogAsJson(EmbeddedKafkaBroker broker) throws Exception {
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
                "sender-test-" + UUID.randomUUID(),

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
            consumer.subscribe(List.of("logs-sender-test"));

            var template = new KafkaTemplate<Object, Object>(producerFactory);

            LogSender sender = new LogSender(template, "logs-sender-test");

            UUID id = UUID.randomUUID();
            String traceId = "0123456789abcdef0123456789abcdef";
            LogEvent event = new LogEvent(
                    id,
                    Instant.parse("2026-10-19T09:00:00Z"),
                    "product-service",
                    LogLevel.INFO,
                    "Catalog viewed",
                    "test",
                    traceId
            );

            // Attend la confirmation de publication dans Kafka.
            sender.send(event).get(10, TimeUnit.SECONDS);

            // Lit le message réellement reçu dans le topic.
            var received = KafkaTestUtils.getSingleRecord(
                    consumer,
                    "logs-sender-test",
                    Duration.ofSeconds(15)
            );

            assertEquals(id.toString(), received.key());

            var json = JsonParser.parseString(received.value()).getAsJsonObject();

            assertEquals(id.toString(), json.get("id").getAsString());
            assertEquals("2026-10-19T09:00:00Z", json.get("timestamp").getAsString());
            assertEquals("product-service", json.get("service").getAsString());
            assertEquals("INFO", json.get("level").getAsString());
            assertEquals("Catalog viewed", json.get("message").getAsString());
            assertEquals("test", json.get("environment").getAsString());
            assertEquals(traceId, json.get("trace_id").getAsString());
        } finally {
            // Ferme le producteur, même si le test échoue.
            producerFactory.destroy();
        }
    }
}