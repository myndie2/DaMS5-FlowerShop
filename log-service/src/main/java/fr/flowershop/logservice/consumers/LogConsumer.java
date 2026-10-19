package fr.flowershop.logservice.messaging;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.services.LogService;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class LogConsumer {

    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final LogService logService;

    public LogConsumer(ObjectMapper objectMapper, Validator validator, LogService logService) {
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.logService = logService;
    }

    // Convertit, valide et enregistre un événement reçu de Kafka.
    @KafkaListener(topics = "${flowershop.kafka.logs-topic}")
    public void consume(String json) {
        LogEntity log = objectMapper.readValue(json, LogEntity.class);

        if (log == null) {
            throw new IllegalArgumentException("Log event must not be null");
        }

        var violations = validator.validate(log);

        if (!violations.isEmpty()) {
            throw new ConstraintViolationException("Invalid log event", violations);
        }

        logService.save(log);
    }
}