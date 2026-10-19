package fr.flowershop.logclient;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

public class LogClient implements AutoCloseable {

    private final LogQueue queue;
    private final LogSender sender;
    private final int batchSize;
    private final ScheduledExecutorService worker;

    public LogClient(LogClientConfig config, LogSender sender) {
        this.queue = new LogQueue(config.queueCapacity());
        this.sender = sender;
        this.batchSize = config.batchSize();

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

    // Ajoute un log sans attendre de place ni contacter Kafka.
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

    // Publie les logs depuis le thread d'arrière-plan.
    private void sendNextBatch() {
        List<LogEvent> batch = queue.drainBatch(batchSize);

        for (LogEvent log : batch) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }

            try {
                // Le thread d'envoi attend la confirmation Kafka.
                sender.send(log).get();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                System.out.println("Log sending interrupted during shutdown");
                return;
            } catch (ExecutionException | RuntimeException exception) {
                // Kafka a échoué ; le traitement continue avec le log suivant.
                System.out.println("Kafka publication failed: log discarded, id=" + log.id());
            }
        }
    }

    // Arrête le traitement ; les logs encore en mémoire peuvent être perdus.
    @Override
    public void close() {
        worker.shutdownNow();
    }
}