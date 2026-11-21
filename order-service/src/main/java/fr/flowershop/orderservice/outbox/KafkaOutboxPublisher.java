package fr.flowershop.orderservice.outbox;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "flowershop.orders.outbox.enabled", havingValue = "true")
public class KafkaOutboxPublisher implements OutboxPublisher {
    private final KafkaTemplate<Object, Object> kafka;
    public KafkaOutboxPublisher(KafkaTemplate<Object, Object> kafka) { this.kafka = kafka; }

    @Override
    public void publish(String topic, String key, String message, Duration timeout) throws Exception {
        kafka.send(topic, key, message).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }
}
