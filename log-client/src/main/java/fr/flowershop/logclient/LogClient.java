package fr.flowershop.logclient;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.time.Duration;

public class LogClient implements AutoCloseable {

    private final LogQueue queue;
    private final LogSender sender;
    private final int batchSize;
    private final ScheduledExecutorService worker;
    private final int maxAttempts;
    private final Duration retryDelay;

    public LogClient(LogClientConfig config, LogSender sender) {
        this.queue = new LogQueue(config.queueCapacity());
        this.sender = sender;
        this.batchSize = config.batchSize();
        this.maxAttempts = config.maxAttempts();
        this.retryDelay = config.retryDelay();

        this.worker = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "log-client-sender");
            thread.setDaemon(true);
            return thread;
        });

        long interval = config.sendInterval().toNanos();

        worker.scheduleWithFixedDelay(
                this::sendNextBatch,
                interval,
                interval,
                TimeUnit.NANOSECONDS
        );
    }

    // Ajoute un log sans attendre de place ni effectuer de requête HTTP.
    public boolean addLog(LogEvent event) {
        if (worker.isShutdown()) {
            System.out.println("Log client stopped: log discarded");
            return false;
        }

        boolean added = queue.offer(event);

        if (!added) {
            System.out.println("Log queue full: log discarded");
        }

        return added;
    }

    // Retire et envoie un lot depuis le thread d'arrière-plan.
    private void sendNextBatch() {
        List<LogEvent> batch = queue.drainBatch(batchSize);

        if (batch.isEmpty()) {
            return;
        }

        try {
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }

                try {
                    int status = sender.sendBatch(batch);

                    if (status == 200) {
                        return;
                    }

                    if (!isTemporaryFailure(status)) {
                        System.out.println("Log batch discarded: HTTP status " + status);
                        return;
                    }
                } catch (IOException exception) {
                    // Une erreur réseau permet une nouvelle tentative.
                }

                if (attempt < maxAttempts) {
                    TimeUnit.NANOSECONDS.sleep(retryDelay.toNanos());
                }
            }

            System.out.println("Log batch discarded after " + maxAttempts + " attempts: " + batch.size() + " logs");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            System.out.println("Log batch interrupted during shutdown");
        } catch (RuntimeException exception) {
            System.out.println("Log batch discarded: processing failed");
        }
    }

    // Identifie les réponses HTTP pour lesquelles un renvoi peut être utile.
    private boolean isTemporaryFailure(int status) {
        return status == 408 || status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    // Arrête le traitement ; les logs encore en mémoire peuvent être perdus.
    @Override
    public void close() {
        worker.shutdownNow();
    }
}