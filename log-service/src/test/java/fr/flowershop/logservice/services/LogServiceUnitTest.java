package fr.flowershop.logservice.services;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.models.LogLevel;
import fr.flowershop.logservice.repositories.LogRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LogServiceUnitTest {

    @Test
    void saveBatchCountsInsertedLogsAndDuplicates() {
        // Préparation
        LogRepository repository = mock(LogRepository.class);
        LogService service = new LogService(repository);

        LogEntity firstLog = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-11T13:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Catalog viewed",
                "test",
                null
        );

        LogEntity secondLog = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-11T13:00:01Z"),
                "product-service",
                LogLevel.WARN,
                "Product unavailable",
                "test",
                null
        );

        when(repository.insertIfAbsent(
                any(UUID.class),
                any(Instant.class),
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                isNull()
        )).thenReturn(1, 0);

        // Exécution
        Map<String, Integer> result = service.saveBatch(List.of(firstLog, secondLog));

        // Vérification
        assertEquals(Map.of(
                "inserted", 1,
                "duplicates", 1
        ), result);
    }
}