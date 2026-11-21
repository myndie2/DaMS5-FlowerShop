package fr.flowershop.orderservice.integration.outbox;

import fr.flowershop.orderservice.outbox.OutboxRelay;
import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"flowershop.orders.outbox.enabled=true", "flowershop.orders.outbox.topic=orders-test",
        "flowershop.orders.outbox.poll-delay=3600000", "spring.datasource.hikari.maximum-pool-size=2"})
@EmbeddedKafka(partitions = 1, topics = "orders-test", bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@DirtiesContext
@Tag("integration")
class KafkaOutboxIntegrationTest extends PostgresTestSupport {
    @Autowired OutboxRelay relay;
    @Autowired OrderRepository orders;
    @Autowired OutboxEventRepository events;
    @Autowired EmbeddedKafkaBroker kafka;
    @Autowired ObjectMapper mapper;

    @Test void brokerReceivesKeyAndVersionedEvent() {
        Instant now = Instant.now();
        Order order = orders.saveAndFlush(new Order("kafka-user", UUID.randomUUID(), 1, UUID.randomUUID().toString(),
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 1, 1000,
                        BigDecimal.ZERO, 0)), 0, now, now.plusSeconds(1800)));
        OutboxEvent event = events.saveAndFlush(new OutboxEvent(order.getId(), "order.created", Map.of("orderId", order.getId().toString()), now));
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBrokersAsString());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (var consumer = new KafkaConsumer<String, String>(props)) {
            consumer.subscribe(List.of("orders-test"));
            relay.poll();
            var deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (event.getId().toString().equals(mapper.readTree(record.value()).path("eventId").asText())) {
                        assertEquals(order.getId().toString(), record.key());
                        assertEquals(1, mapper.readTree(record.value()).path("schemaVersion").asInt());
                        assertNotNull(events.findById(event.getId()).orElseThrow().getPublishedAt());
                        return;
                    }
                }
            }
            fail("Événement absent du broker Kafka de test.");
        }
    }
}
