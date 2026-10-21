package fr.flowershop.logservice.consumers;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.models.LogLevel;
import fr.flowershop.logservice.services.LogService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LogConsumerUnitTest {

    @Test
    void countsStorageFailureAndPropagatesException() {
        ObjectMapper mapper = mock(ObjectMapper.class);
        Validator validator = mock(Validator.class);
        LogService service = mock(LogService.class);

        LogEntity log = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-21T12:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Storage failure test",
                "test",
                null
        );

        String json = "{\"message\":\"test\"}";

        // La conversion et la validation réussissent dans ce scénario.
        when(mapper.readValue(json, LogEntity.class)).thenReturn(log);
        when(validator.validate(log)).thenReturn(Set.of());

        var failure = new DataAccessResourceFailureException("Database unavailable");
        when(service.save(log)).thenThrow(failure);

        var registry = new SimpleMeterRegistry();

        try {
            LogConsumer consumer = new LogConsumer(mapper, validator, service, registry);

            // L'exception doit rester visible pour le gestionnaire Kafka.
            var thrown = assertThrows(
                    DataAccessResourceFailureException.class,
                    () -> consumer.consume(json)
            );

            assertSame(failure, thrown);

            assertEquals(1.0, registry.get("flowershop.logs.storage.failures").counter().count());
            assertEquals(0.0, registry.get("flowershop.logs.invalid").counter().count());
        } finally {
            registry.close();
        }
    }
}