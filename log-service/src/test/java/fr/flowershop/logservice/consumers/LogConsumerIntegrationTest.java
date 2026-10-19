package fr.flowershop.logservice.consumers;

import fr.flowershop.logservice.repositories.LogRepository;
import fr.flowershop.logservice.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
class LogConsumerIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    KafkaTemplate<Object, Object> kafkaTemplate;

    @Autowired
    LogRepository logRepository;

    @Test
    void savesValidKafkaLogInPostgres() throws Exception {
        UUID id = UUID.randomUUID();

        String json = """
                {
                  "id": "%s",
                  "timestamp": "2026-10-19T08:00:00Z",
                  "service": "product-service",
                  "level": "INFO",
                  "message": "Kafka integration test",
                  "environment": "test",
                  "trace_id": "0123456789abcdef0123456789abcdef"
                }
                """.formatted(id);

        // Attend la confirmation de publication dans Kafka.
        kafkaTemplate.send("logs-test", id.toString(), json).get(10, TimeUnit.SECONDS);

        // Attend que le consommateur ait enregistré le log.
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            var result = logRepository.findById(id);

            assertTrue(result.isPresent(), "The log should be stored in PostgreSQL");

            var saved = result.orElseThrow();

            assertEquals("product-service", saved.getService());
            assertEquals("Kafka integration test", saved.getMessage());
            assertEquals("0123456789abcdef0123456789abcdef", saved.getTraceId());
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
}