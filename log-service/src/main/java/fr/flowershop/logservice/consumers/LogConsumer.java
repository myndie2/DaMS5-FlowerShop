package fr.flowershop.logservice.consumers;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.services.LogService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class LogConsumer {

    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final LogService logService;
    private final Counter invalidLogs;
    private final Counter storageFailures;
    private final MeterRegistry registry;
    private final Timer processingTime;

    public LogConsumer(ObjectMapper objectMapper, Validator validator, LogService logService, MeterRegistry registry) {
        this.registry = registry;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.logService = logService;
        this.invalidLogs = Counter.builder("flowershop.logs.invalid")
                .description("Invalid log processing attempts")
                .register(registry);
        this.storageFailures = Counter.builder("flowershop.logs.storage.failures")
                .description("Failed log storage attempts")
                .register(registry);
        this.processingTime = Timer.builder("flowershop.logs.processing")
                .description("Duration of each Kafka log processing attempt")
                .register(registry);
    }

    // Convertit, valide et enregistre un événement reçu de Kafka.
    @KafkaListener(topics = "${flowershop.kafka.logs-topic}")
    public void consume(String json) {
        Timer.Sample sample = Timer.start(registry);

        try {
            LogEntity log;

            try {
                log = objectMapper.readValue(json, LogEntity.class);

                if (log == null) {
                    throw new IllegalArgumentException("Log event must not be null");
                }

                var violations = validator.validate(log);

                if (!violations.isEmpty()) {
                    throw new ConstraintViolationException("Invalid log event", violations);
                }
            } catch (JacksonException | ConstraintViolationException | IllegalArgumentException exception) {
                // Compte cette tentative invalide puis laisse Kafka gérer l'échec.
                invalidLogs.increment();
                throw exception;
            }

            try {
                logService.save(log);
            } catch (DataAccessException | TransactionException exception) {
                // Le retour de save() inclut le commit de la transaction.
                storageFailures.increment();
                throw exception;
            }
        } finally {
            // Enregistre la durée, même si une exception est remontée.
            sample.stop(processingTime);
        }
    }
}