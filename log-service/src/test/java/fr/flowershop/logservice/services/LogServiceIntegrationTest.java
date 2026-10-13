package fr.flowershop.logservice.services;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.models.LogLevel;
import fr.flowershop.logservice.repositories.LogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.UUID;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Testcontainers
class LogServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Autowired
    LogService logService;

    @Autowired
    LogRepository logRepository;

    @BeforeEach
    void cleanDatabase() {
        logRepository.deleteAll();
    }

    @Test
    void savesValidLogInPostgres() {
        // Préparation
        UUID id = UUID.randomUUID();

        LogEntity log = new LogEntity(
                id,
                Instant.parse("2026-10-11T13:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Catalog viewed",
                "test",
                null
        );

        // Exécution
        logService.save(log);

        // Vérification par une lecture en base
        LogEntity saved = logRepository.findById(id)
                .orElseThrow();

        assertEquals(1L, logRepository.count());
        assertEquals(id, saved.getId());
        assertEquals(log.getTimestamp(), saved.getTimestamp());
        assertEquals("product-service", saved.getService());
        assertEquals(LogLevel.INFO, saved.getLevel());
        assertEquals("Catalog viewed", saved.getMessage());
        assertEquals("test", saved.getEnvironment());
        assertNull(saved.getTraceId());
    }

    @Test
    void ignoresDuplicateWithoutChangingOriginalLog() {
        UUID id = UUID.randomUUID();

        LogEntity original = new LogEntity(
                id,
                Instant.parse("2026-10-11T13:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Original message",
                "test",
                "0123456789abcdef0123456789abcdef"
        );

        LogEntity duplicate = new LogEntity(
                id,
                Instant.parse("2026-10-11T14:00:00Z"),
                "order-service",
                LogLevel.ERROR,
                "Modified message",
                "production",
                null
        );

        logService.save(original);
        LogEntity returned = logService.save(duplicate);

        LogEntity stored = logRepository.findById(id).orElseThrow();

        assertEquals(1L, logRepository.count());
        assertEquals(original.getTimestamp(), stored.getTimestamp());
        assertEquals(original.getService(), stored.getService());
        assertEquals(original.getLevel(), stored.getLevel());
        assertEquals(original.getMessage(), stored.getMessage());
        assertEquals(original.getEnvironment(), stored.getEnvironment());
        assertEquals(original.getTraceId(), stored.getTraceId());

        assertEquals(original.getMessage(), returned.getMessage());
    }

    @Test
    void savesBatchAndIgnoresItsResend() {
        LogEntity firstLog = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-11T13:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "First batch log",
                "test",
                null
        );

        LogEntity secondLog = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-11T13:00:01Z"),
                "product-service",
                LogLevel.WARN,
                "Second batch log",
                "test",
                null
        );

        List<LogEntity> batch = List.of(firstLog, secondLog);

        // Premier envoi : deux nouveaux logs
        Map<String, Integer> firstResult = logService.saveBatch(batch);
        assertEquals(Map.of("inserted", 2, "duplicates", 0), firstResult);
        assertEquals(2L, logRepository.count());

        // Renvoi : deux doublons, aucune nouvelle ligne
        Map<String, Integer> resendResult = logService.saveBatch(batch);
        assertEquals(Map.of("inserted", 0, "duplicates", 2), resendResult);
        assertEquals(2L, logRepository.count());

        assertEquals(
                "First batch log",
                logRepository.findById(firstLog.getId())
                        .orElseThrow().getMessage()
        );
        assertEquals(
                "Second batch log",
                logRepository.findById(secondLog.getId())
                        .orElseThrow().getMessage()
        );
    }


    @Test
    void rollsBackEntireBatchWhenAnInsertionFails() {
        LogEntity validLog = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-11T13:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "This insertion must be rolled back",
                "test",
                null
        );

        LogEntity invalidLog = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-11T13:00:01Z"),
                "x".repeat(101),
                LogLevel.ERROR,
                "Service name exceeds database limit",
                "test",
                null
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> logService.saveBatch(List.of(validLog, invalidLog))
        );

        assertEquals(0L, logRepository.count());
    }
}