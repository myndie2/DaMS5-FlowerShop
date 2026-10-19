package fr.flowershop.logclient;

import org.springframework.kafka.core.KafkaTemplate;
import java.util.concurrent.CompletableFuture;

public class LogSender {

    private final KafkaTemplate<Object, Object> template;
    private final String topic;
    private final LogJson logJson = new LogJson();

    public LogSender(KafkaTemplate<Object, Object> template, String topic) {
        if (topic == null || topic.isBlank()) {
            throw new IllegalArgumentException("Log topic must not be blank");
        }

        this.template = template;
        this.topic = topic;
    }

    // Publie un événement et retourne sa confirmation Kafka.
    public CompletableFuture<?> send(LogEvent log) {
        String json = logJson.toJson(log);

        return template.send(topic, log.id().toString(), json);
    }
}