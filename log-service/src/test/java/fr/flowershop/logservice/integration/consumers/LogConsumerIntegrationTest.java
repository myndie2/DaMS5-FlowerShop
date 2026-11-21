package fr.flowershop.logservice.integration.consumers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logservice.repositories.LogRepository;
import fr.flowershop.logservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.test.utils.ContainerTestUtils;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.micrometer.core.instrument.MeterRegistry;

@SpringBootTest(properties = {
        "flowershop.kafka.logs-topic=logs-test",
        "spring.kafka.consumer.group-id=log-service-test",
        "spring.kafka.listener.auto-startup=true"
})
@EmbeddedKafka(
        partitions = 1,
        topics = {"logs-test", "logs-test-dlt"},
        bootstrapServersProperty = "spring.kafka.bootstrap-servers"
)
@DirtiesContext
@Tag("integration")
class LogConsumerIntegrationTest extends PostgresTestSupport {

    @Autowired
    KafkaTemplate<Object, Object> kafkaTemplate;

    @Autowired
    LogRepository logRepository;

    @Autowired
    EmbeddedKafkaBroker kafkaBroker;

    @Autowired
    KafkaListenerEndpointRegistry listenerRegistry;

    @Autowired
    MeterRegistry registry;

    @BeforeEach
    void waitForConsumerAssignment() {
        assertFalse(
                listenerRegistry.getListenerContainers().isEmpty(),
                "The Kafka listener must be registered"
        );

        listenerRegistry.getListenerContainers().forEach(container ->
                ContainerTestUtils.waitForAssignment(container, 1)
        );
    }

    @Test
    void savesValidKafkaLogInPostgres() throws Exception {
        UUID id = UUID.randomUUID();

        var contract = (ObjectNode) new ObjectMapper()
                .readTree(Path.of("../tests/contracts/kafka-log-event.json").toFile());
        contract.put("id", id.toString());
        String json = contract.toString();

        // Attend la confirmation de publication dans Kafka.
        kafkaTemplate.send("logs-test", id.toString(), json).get(10, TimeUnit.SECONDS);

        // Attend que le consommateur ait enregistré le log.
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            var result = logRepository.findById(id);

            assertTrue(result.isPresent(), "The log should be stored in PostgreSQL");

            var saved = result.orElseThrow();

            assertEquals(Instant.parse(contract.required("timestamp").asString()), saved.getTimestamp());
            assertEquals(contract.required("service").asString(), saved.getService());
            assertEquals(contract.required("level").asString(), saved.getLevel().name());
            assertEquals(contract.required("message").asString(), saved.getMessage());
            assertEquals(contract.required("environment").asString(), saved.getEnvironment());
            assertEquals(contract.required("trace_id").asString(), saved.getTraceId());
        });
    }

    @Test
    void ignoresDuplicateKafkaLogWithoutChangingOriginal() throws Exception {
        UUID id = UUID.randomUUID();
        UUID markerId = UUID.randomUUID();

        String original = """
            {
              "id": "%s",
              "timestamp": "2026-10-19T08:00:00Z",
              "service": "product-service",
              "level": "INFO",
              "message": "Original message",
              "environment": "test"
            }
            """.formatted(id);

        // Même identifiant, mais contenu différent.
        String duplicate = original.replace("Original message", "Modified message");

        // Un événement distinct envoyé après le doublon.
        String marker = original.replace(id.toString(), markerId.toString());

        kafkaTemplate.send("logs-test", id.toString(), original).get(10, TimeUnit.SECONDS);

        kafkaTemplate.send("logs-test", id.toString(), duplicate).get(10, TimeUnit.SECONDS);

        kafkaTemplate.send("logs-test", markerId.toString(), marker).get(10, TimeUnit.SECONDS);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertTrue(
                    logRepository.existsById(markerId),
                    "The consumer should have processed the following event"
            );

            var saved = logRepository.findById(id);
            assertTrue(saved.isPresent());
            assertEquals(
                    "Original message",
                    saved.orElseThrow().getMessage()
            );
        });
    }

    @Test
    void sendsInvalidLogToDeadLetterTopic() throws Exception {
        var invalid = registry.get("flowershop.logs.invalid").counter();
        double invalidBefore = invalid.count();

        UUID id = UUID.randomUUID();

        String json = """
            {
              "id": "%s",
              "timestamp": "2026-10-19T08:00:00Z",
              "service": "product-service",
              "level": "INFO",
              "message": "",
              "environment": "test"
            }
            """.formatted(id);

        // Prépare un consommateur de test pour lire le topic d'erreurs.
        Map<String, Object> properties = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                kafkaBroker.getBrokersAsString(),

                ConsumerConfig.GROUP_ID_CONFIG,
                "dlt-test-" + UUID.randomUUID(),

                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,
                false,

                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest"
        );

        try (var consumer = new KafkaConsumer<String, String>(
                properties,
                new StringDeserializer(),
                new StringDeserializer()
        )) {
            TopicPartition partition = new TopicPartition("logs-test-dlt", 0);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));

            // Publie le log invalide dans le topic habituel.
            kafkaTemplate.send("logs-test", id.toString(), json).get(10, TimeUnit.SECONDS);

            // Attend son arrivée dans le topic d'erreurs.
            var rejected = KafkaTestUtils.getSingleRecord(
                    consumer,
                    "logs-test-dlt",
                    Duration.ofSeconds(20)
            );

            assertEquals(id.toString(), rejected.key());
            assertEquals(json, rejected.value());
            assertFalse(logRepository.existsById(id));
            assertEquals(invalidBefore + 4, invalid.count()); // Premier traitement et trois nouvelles tentatives avant la DLT.
        }
    }

    @Test
    void consumesLogPublishedWhileListenerWasStopped() throws Exception {
        UUID id = UUID.randomUUID();

        String json = """
            {
              "id": "%s",
              "timestamp": "2026-10-19T09:00:00Z",
              "service": "product-service",
              "level": "INFO",
              "message": "Published while listener was stopped",
              "environment": "test"
            }
            """.formatted(id);

        CountDownLatch stopped = new CountDownLatch(1);

        try {
            // Attend l'arrêt effectif du consommateur.
            listenerRegistry.stop(stopped::countDown);

            assertTrue(
                    stopped.await(10, TimeUnit.SECONDS),
                    "The listener should stop"
            );

            // Kafka reçoit le message pendant que le consommateur est arrêté.
            kafkaTemplate.send("logs-test", id.toString(), json).get(10, TimeUnit.SECONDS);

            assertFalse(logRepository.existsById(id));
        } finally {
            // Redémarre aussi le consommateur si une vérification échoue.
            listenerRegistry.start();
        }

        // Le même groupe reprend la lecture et enregistre le message.
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            var saved = logRepository.findById(id);

            assertTrue(saved.isPresent());

            assertEquals(
                    "Published while listener was stopped",
                    saved.orElseThrow().getMessage()
            );
        });
    }
}