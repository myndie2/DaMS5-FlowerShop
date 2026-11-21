package fr.flowershop.logclient.unit.messaging;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogQueue;
import fr.flowershop.logclient.LogLevel;
import fr.flowershop.logclient.LogEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class LogQueueUnitTest {

    private LogEvent createLog(String message) {
        return new LogEvent(
                UUID.randomUUID(),
                Instant.parse("2026-10-13T09:00:00Z"),
                "product-service",
                LogLevel.INFO,
                message,
                "test",
                null
        );
    }

    @Test
    void refusesNewLogWhenFullAndAcceptsItAfterTakingBatch() {
        // Préparation : une file limitée à deux logs.
        LogQueue queue = new LogQueue(2);
        LogEvent first = createLog("First log");
        LogEvent second = createLog("Second log");
        LogEvent third = createLog("Third log");

        // Les deux premiers logs sont acceptés ; le troisième est refusé.
        assertTrue(queue.offer(first));
        assertTrue(queue.offer(second));
        assertFalse(queue.offer(third));
        assertEquals(2, queue.size());

        // Retirer le premier log libère une place.
        assertEquals(List.of(first), queue.drainBatch(1));
        assertEquals(1, queue.size());

        // Le troisième log peut maintenant être ajouté.
        assertTrue(queue.offer(third));

        // Les logs restants sont retirés dans leur ordre d'arrivée.
        assertEquals(List.of(second, third), queue.drainBatch(10));
        assertEquals(0, queue.size());
    }
}