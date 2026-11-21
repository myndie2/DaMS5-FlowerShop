package fr.flowershop.orderservice.outbox;

import java.time.Duration;

public interface OutboxPublisher {
    void publish(String topic, String key, String message, Duration timeout) throws Exception;
}
