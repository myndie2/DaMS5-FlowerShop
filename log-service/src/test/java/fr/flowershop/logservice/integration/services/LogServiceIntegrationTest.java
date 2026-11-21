package fr.flowershop.logservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logservice.services.LogService;
import fr.flowershop.logservice.support.PostgresTestSupport;
import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.models.LogLevel;
import fr.flowershop.logservice.repositories.LogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.micrometer.core.instrument.MeterRegistry;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@Tag("integration")
class LogServiceIntegrationTest extends PostgresTestSupport {

    @Autowired
    LogService logService;

    @Autowired
    LogRepository logRepository;

    @Autowired
    MeterRegistry registry;

    @Autowired
    PlatformTransactionManager transactionManager;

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
    void countsStoredLogsAndDuplicates() {
        var stored = registry.get("flowershop.logs.stored").counter();
        var duplicates = registry.get("flowershop.logs.duplicates").counter();

        // Les autres tests peuvent avoir déjà augmenté les compteurs.
        double storedBefore = stored.count();
        double duplicatesBefore = duplicates.count();

        LogEntity log = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-21T12:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Metrics test",
                "test",
                null
        );

        // Premier enregistrement : un nouveau log.
        logService.save(log);

        assertEquals(storedBefore + 1, stored.count());
        assertEquals(duplicatesBefore, duplicates.count());

        // Même identifiant : un doublon, sans nouvelle insertion.
        logService.save(log);

        assertEquals(storedBefore + 1, stored.count());
        assertEquals(duplicatesBefore + 1, duplicates.count());
    }

    @Test
    void doesNotCountLogWhenTransactionIsRolledBack() {
        var stored = registry.get("flowershop.logs.stored").counter();
        var duplicates = registry.get("flowershop.logs.duplicates").counter();

        double storedBefore = stored.count();
        double duplicatesBefore = duplicates.count();

        LogEntity log = new LogEntity(
                UUID.randomUUID(),
                Instant.parse("2026-10-21T12:00:00Z"),
                "product-service",
                LogLevel.INFO,
                "Rolled back metrics test",
                "test",
                null
        );

        // Ouvre une transaction que save() rejoint.
        TransactionTemplate transaction = new TransactionTemplate(
                transactionManager
        );

        transaction.executeWithoutResult(status -> {
            logService.save(log);

            // Le commit n'a pas encore eu lieu : rien ne doit être compté.
            assertEquals(storedBefore, stored.count());

            // Annule volontairement la transaction.
            status.setRollbackOnly();
        });

        assertFalse(logRepository.existsById(log.getId()));
        assertEquals(storedBefore, stored.count());
        assertEquals(duplicatesBefore, duplicates.count());
    }
}