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

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
}