package fr.flowershop.logclient.unit.client;

import org.junit.jupiter.api.Tag;
import fr.flowershop.logclient.LogSender;
import fr.flowershop.logclient.LogLevel;
import fr.flowershop.logclient.LogEvent;
import fr.flowershop.logclient.LogClientConfig;
import fr.flowershop.logclient.LogClient;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("unit")
class LogClientUnitTest {

    @Test
    void acceptsLogsWhileKafkaConfirmationIsPending() throws Exception {
        LogSender sender = mock(LogSender.class);

        // Cette confirmation reste en attente pour simuler un envoi bloqué.
        CompletableFuture<Void> confirmation = new CompletableFuture<>();
        CountDownLatch sendingStarted = new CountDownLatch(1);

        doAnswer(invocation -> {
            sendingStarted.countDown();
            return confirmation;
        }).when(sender).send(any(LogEvent.class));

        LogClientConfig config = new LogClientConfig(
                1, 1, Duration.ofMillis(10)
        );

        LogEvent first = event("First log");
        LogEvent second = event("Second log");
        LogEvent third = event("Third log");

        try (LogClient client = new LogClient(config, sender)) {
            assertTrue(client.addLog(first));

            // Attend que le premier log soit retiré de la file pour l'envoi.
            assertTrue(
                    sendingStarted.await(5, TimeUnit.SECONDS),
                    "The background thread should start sending"
            );

            // L'ajout doit terminer même si la confirmation Kafka n'arrive pas.
            assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
                assertTrue(client.addLog(second));

                // La file n'a qu'une place : le troisième log est refusé.
                assertFalse(client.addLog(third));
            });

            // Le thread attend encore la confirmation du premier log.
            verify(sender, times(1)).send(first);
            verifyNoMoreInteractions(sender);
        }
    }

    // Crée un événement pour le test.
    private LogEvent event(String message) {
        return new LogEvent(
                UUID.randomUUID(),
                Instant.parse("2026-10-19T09:00:00Z"),
                "product-service",
                LogLevel.INFO,
                message,
                "test",
                null
        );
    }

    @Test
    void continuesWithNextLogAfterPublicationFailure() throws Exception {
        LogSender sender = mock(LogSender.class);

        LogEvent first = event("Failed log");
        LogEvent second = event("Following log");

        CountDownLatch secondSent = new CountDownLatch(1);

        // Simule une publication définitivement échouée.
        doReturn(CompletableFuture.failedFuture(
                new IllegalStateException("Kafka publication failed")
        )).when(sender).send(first);

        // Le log suivant peut être publié normalement.
        doAnswer(invocation -> {
            secondSent.countDown();
            return CompletableFuture.completedFuture(null);
        }).when(sender).send(second);

        LogClientConfig config = new LogClientConfig(
                2, 1, Duration.ofMillis(10)
        );

        try (LogClient client = new LogClient(config, sender)) {
            assertTrue(client.addLog(first));
            assertTrue(client.addLog(second));

            assertTrue(
                    secondSent.await(5, TimeUnit.SECONDS),
                    "The following log should be sent after the failure"
            );

            var order = inOrder(sender);
            order.verify(sender).send(first);
            order.verify(sender).send(second);
        }
    }

}