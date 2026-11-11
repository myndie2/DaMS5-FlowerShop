package fr.flowershop.gateway.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

/** Kafka de test, pret avant le demarrage du client de logs et sans connexion reseau. */
public final class RecordingKafkaTemplate extends KafkaTemplate<Object, Object> {

    private final ConcurrentLinkedQueue<Message> messages = new ConcurrentLinkedQueue<>();
    private volatile CompletableFuture<SendResult<Object, Object>> response =
            CompletableFuture.failedFuture(new IllegalStateException("simulated outage"));

    public RecordingKafkaTemplate() {
        super(new DefaultKafkaProducerFactory<>(Map.of()));
    }

    @Override
    public CompletableFuture<SendResult<Object, Object>> send(String topic, Object key, Object payload) {
        var result = response;
        messages.add(new Message(topic, key, payload, result));
        return result;
    }

    public void respondWith(CompletableFuture<SendResult<Object, Object>> result) {
        response = java.util.Objects.requireNonNull(result);
    }

    public List<Message> messages() {
        return List.copyOf(messages);
    }

    public record Message(String topic, Object key, Object payload,
                          CompletableFuture<SendResult<Object, Object>> result) {
    }
}
